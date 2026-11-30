package com.periscang20.app.ocr

import android.graphics.Bitmap
import com.google.mlkit.vision.barcode.BarcodeScanner
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

/**
 * Lecture des codes-barres par la caméra (ML Kit, modèle embarqué : hors connexion).
 * Formats des étiquettes de prix : EAN-13/8, UPC, Code 128/39, ITF, DataMatrix, QR.
 */
class BarcodeEngine {
    private val scanner: BarcodeScanner = BarcodeScanning.getClient(OPTIONS)

    /** Codes lus sur l'image ; les EAN/UPC valides en premier. Liste vide en cas d'échec. */
    suspend fun scan(bitmap: Bitmap): List<String> = suspendCancellableCoroutine { cont ->
        scanner.process(InputImage.fromBitmap(bitmap, 0))
            .addOnSuccessListener { list -> if (cont.isActive) cont.resume(sort(list)) }
            .addOnFailureListener { if (cont.isActive) cont.resume(emptyList()) }
    }

    fun close() = scanner.close()

    companion object {
        val OPTIONS: BarcodeScannerOptions = BarcodeScannerOptions.Builder()
            .setBarcodeFormats(
                Barcode.FORMAT_EAN_13, Barcode.FORMAT_EAN_8, Barcode.FORMAT_UPC_A, Barcode.FORMAT_UPC_E,
                Barcode.FORMAT_CODE_128, Barcode.FORMAT_CODE_39, Barcode.FORMAT_ITF,
                Barcode.FORMAT_DATA_MATRIX, Barcode.FORMAT_QR_CODE,
            )
            .build()

        fun sort(list: List<Barcode>): List<String> =
            list.mapNotNull { it.rawValue?.trim()?.takeIf { v -> v.isNotEmpty() } }
                .distinct()
                .sortedByDescending { Ean.isValid(it) }
    }
}
