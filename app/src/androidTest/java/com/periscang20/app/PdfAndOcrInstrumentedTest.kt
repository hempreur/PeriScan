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
}
