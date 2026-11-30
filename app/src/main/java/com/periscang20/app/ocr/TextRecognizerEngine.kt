package com.periscang20.app.ocr

import android.graphics.Bitmap
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Reconnaissance de texte ML Kit (modèle latin embarqué dans l'APK : fonctionne hors connexion).
 * Le texte est reconstruit bloc par bloc, ligne par ligne, de haut en bas, pour que
 * l'analyse des mots-clés autour des dates reste fiable sur les étiquettes multi-lignes.
 */
class TextRecognizerEngine {
    private val recognizer: TextRecognizer =
        TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)

    suspend fun recognize(bitmap: Bitmap): String = recognize(InputImage.fromBitmap(bitmap, 0))

    suspend fun recognize(image: InputImage): String = suspendCancellableCoroutine { cont ->
        recognizer.process(image)
            .addOnSuccessListener { text -> if (cont.isActive) cont.resume(toOrderedText(text)) }
            .addOnFailureListener { e -> if (cont.isActive) cont.resumeWithException(e) }
    }

    fun close() = recognizer.close()

    companion object {
        fun toOrderedText(text: Text): String {
            val lines = text.textBlocks.flatMap { it.lines }
            // Tri de haut en bas puis de gauche à droite (tolérance d'une demi-hauteur de ligne).
            val sorted = lines.sortedWith { a, b ->
                val ra = a.boundingBox
                val rb = b.boundingBox
                if (ra == null || rb == null) return@sortedWith 0
                val tolerance = (minOf(ra.height(), rb.height()) / 2).coerceAtLeast(1)
                if (kotlin.math.abs(ra.centerY() - rb.centerY()) <= tolerance) ra.left.compareTo(rb.left)
                else ra.centerY().compareTo(rb.centerY())
            }
            // Fusionne les lignes situées sur la même hauteur (ex. « DLC : » | « 05/12/2026 »).
            val out = StringBuilder()
            var lastCenter: Int? = null
            var lastHeight = 0
            for (line in sorted) {
                val box = line.boundingBox
                val center = box?.centerY()
                if (center != null && lastCenter != null &&
                    kotlin.math.abs(center - lastCenter) <= (minOf(lastHeight, box.height()) / 2).coerceAtLeast(1)
                ) {
                    out.append(' ').append(line.text)
                } else {
                    if (out.isNotEmpty()) out.append('\n')
                    out.append(line.text)
                }
                if (center != null) { lastCenter = center; lastHeight = box.height() }
            }
            return out.toString()
        }
    }
}
