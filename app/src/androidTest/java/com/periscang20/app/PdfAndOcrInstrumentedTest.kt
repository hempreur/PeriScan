package com.periscang20.app

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.periscang20.app.data.db.PeriScanDatabase
import com.periscang20.app.data.repository.InventoryRepository
import com.periscang20.app.data.repository.ProductRepository
import com.periscang20.app.domain.model.DateType
import com.periscang20.app.domain.model.NewProduct
import com.periscang20.app.ocr.LabelAnalyzer
import com.periscang20.app.ocr.TextRecognizerEngine
import com.periscang20.app.pdf.PdfActions
import com.periscang20.app.pdf.PdfReportGenerator
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.time.Instant
import java.time.LocalDate

/**
 * Tests sur appareil/émulateur réel :
 *  - n°14 : génération d'un PDF de plusieurs pages à partir de la base Room ;
 *  - OCR ML Kit réel sur une étiquette dessinée (aucune simulation).
 */
@RunWith(AndroidJUnit4::class)
class PdfAndOcrInstrumentedTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun multiPagePdf_fromDatabase() = runBlocking<Unit> {
        val db = Room.inMemoryDatabaseBuilder(context, PeriScanDatabase::class.java).build()
        val inv = InventoryRepository(db, null).create("TEST PDF", LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 7))
        val repo = ProductRepository(db, null)
        repeat(150) { i ->
            repo.add(
                inv.id,
                NewProduct(
                    name = "Produit n°${i + 1} " + if (i % 9 == 0) "avec un nom très long qui doit passer sur plusieurs lignes dans le tableau" else "",
                    ocrText = "", expiryDate = LocalDate.of(2026, 12, 1 + (i % 9)), dateType = DateType.DLC,
                    scannedAt = Instant.now(), photoPath = null, comment = if (i % 11 == 0) "Commentaire" else null,
                ),
            )
        }
        val products = repo.getSorted(inv.id)
        val out = File(context.cacheDir, "pdf_test").apply { deleteRecursively(); mkdirs() }
        val result = PdfReportGenerator(context).generate(
            PdfReportGenerator.Input(inv, products, LocalDate.of(2026, 12, 3), 2, "Test"),
            out,
        )
        assertTrue(result.file.length() > 0)
        assertTrue("au moins 4 pages attendues, obtenu ${result.pageCount}", result.pageCount >= 4)
        assertEquals(result.pageCount, PdfActions.pageCount(result.file))
        db.close()
    }

    @Test
    fun realOcr_readsDlcFromRenderedLabel() = runBlocking<Unit> {
        val bmp = Bitmap.createBitmap(1400, 520, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(Color.WHITE)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK; textSize = 64f; typeface = Typeface.DEFAULT_BOLD }
        c.drawText("JAMBON BLANC", 60f, 120f, p)
        p.typeface = Typeface.DEFAULT
        c.drawText("A consommer jusqu'au : 05/12/2026", 60f, 260f, p)
        c.drawText("Lot 4512", 60f, 400f, p)

        val engine = TextRecognizerEngine()
        val text = engine.recognize(bmp)
        engine.close()
        val analysis = LabelAnalyzer({ LocalDate.of(2026, 11, 30) }).analyze(text)
        assertEquals("Texte lu : $text", LocalDate.of(2026, 12, 5), analysis.proposed?.date)
        assertEquals(DateType.DLC, analysis.proposed?.type)
        assertTrue("Nom lu : ${analysis.productName}", analysis.productName?.contains("JAMBON", ignoreCase = true) == true)
    }

    /** Lecture réelle d'un code EAN-13 dessiné, par le module ML Kit Barcode (hors connexion). */
    @Test
    fun realBarcode_readsEan13() = runBlocking<Unit> {
        val code = "3270190207924"
        val bmp = drawEan13(code, module = 6, height = 260)
        val engine = com.periscang20.app.ocr.BarcodeEngine()
        val codes = engine.scan(bmp)
        engine.close()
        assertTrue("Codes lus : $codes", codes.contains(code))
    }

    private fun drawEan13(code: String, module: Int, height: Int): Bitmap {
        val l = arrayOf("0001101", "0011001", "0010011", "0111101", "0100011", "0110001", "0101111", "0111011", "0110111", "0001011")
        val g = arrayOf("0100111", "0110011", "0011011", "0100001", "0011101", "0111001", "0000101", "0010001", "0001001", "0010111")
        val r = arrayOf("1110010", "1100110", "1101100", "1000010", "1011100", "1001110", "1010000", "1000100", "1001000", "1110100")
        val parity = arrayOf("LLLLLL", "LLGLGG", "LLGGLG", "LLGGGL", "LGLLGG", "LGGLLG", "LGGGLL", "LGLGLG", "LGLGGL", "LGGLGL")
        val d = code.map { it - '0' }
        val sb = StringBuilder("101")
        for (i in 1..6) sb.append(if (parity[d[0]][i - 1] == 'L') l[d[i]] else g[d[i]])
        sb.append("01010")
        for (i in 7..12) sb.append(r[d[i]])
        sb.append("101")
        val quiet = 12
        val bmp = Bitmap.createBitmap((sb.length + 2 * quiet) * module, height, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(Color.WHITE)
        val p = Paint().apply { color = Color.BLACK }
        sb.forEachIndexed { i, ch ->
            if (ch == '1') c.drawRect(((quiet + i) * module).toFloat(), 20f, ((quiet + i + 1) * module).toFloat(), (height - 20).toFloat(), p)
        }
        return bmp
    }
}
