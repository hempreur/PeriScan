package com.periscang20.app.camera

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Matrix
import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import com.periscang20.app.ocr.LabelAnalysis
import com.periscang20.app.ocr.LabelAnalyzer
import com.periscang20.app.ocr.TextRecognizerEngine
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/** Zone de cadrage, en fraction de la prévisualisation (centrée). */
data class ScanFrame(
    val widthFraction: Float = 0.88f,
    val heightFraction: Float = 0.34f,
    /** Position verticale du centre du cadre (0 = haut, 1 = bas), au-dessus des commandes. */
    val centerYFraction: Float = 0.38f,
)

/**
 * Pilote CameraX : caméra arrière uniquement, prévisualisation, capture haute qualité et
 * analyse en direct facultative (détection automatique).
 */
class CameraController(private val context: Context) {
    private var provider: ProcessCameraProvider? = null
    private var camera: Camera? = null
    private var imageCapture: ImageCapture? = null
    private var analysis: ImageAnalysis? = null
    private val analysisExecutor: ExecutorService = Executors.newSingleThreadExecutor()
    private val liveRecognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)

    val hasFlash: Boolean get() = camera?.cameraInfo?.hasFlashUnit() == true

    /**
     * Lie la caméra au cycle de vie. [onError] est appelé si aucune caméra arrière n'est
     * disponible ou si l'ouverture échoue.
     */
    fun bind(
        owner: LifecycleOwner,
        previewView: PreviewView,
        liveAnalysis: Boolean,
        labelAnalyzer: LabelAnalyzer,
        onLive: (LabelAnalysis, Int) -> Unit,
        onReady: () -> Unit,
        onError: (String) -> Unit,
    ) {
        val future = ProcessCameraProvider.getInstance(context)
        future.addListener({
            try {
                val p = future.get()
                provider = p
                if (!p.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA)) {
                    onError("Aucune caméra arrière n'est disponible sur cet appareil.")
                    return@addListener
                }
                val preview = Preview.Builder().build().also { it.setSurfaceProvider(previewView.surfaceProvider) }
                val capture = ImageCapture.Builder()
                    .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                    .build()
                imageCapture = capture
                val useCases = mutableListOf(preview, capture)
                if (liveAnalysis) {
                    val a = ImageAnalysis.Builder()
                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                        .build()
                    a.setAnalyzer(analysisExecutor, LiveAnalyzer(labelAnalyzer, onLive))
                    analysis = a
                    useCases += a
                } else {
                    analysis = null
                }
                p.unbindAll()
                camera = p.bindToLifecycle(owner, CameraSelector.DEFAULT_BACK_CAMERA, *useCases.toTypedArray())
                onReady()
            } catch (e: Exception) {
                onError("Impossible d'ouvrir la caméra : ${e.message ?: e.javaClass.simpleName}")
            }
        }, ContextCompat.getMainExecutor(context))
    }

    fun setTorch(on: Boolean) {
        camera?.cameraControl?.enableTorch(on)
    }

    /**
     * Capture une photo, la redresse et la recadre sur la zone de scan visible à l'écran.
     */
    fun capture(viewWidth: Int, viewHeight: Int, frame: ScanFrame, onResult: (Bitmap) -> Unit, onError: (String) -> Unit) {
        val capture = imageCapture ?: return onError("La caméra n'est pas prête.")
        capture.takePicture(
            ContextCompat.getMainExecutor(context),
            object : ImageCapture.OnImageCapturedCallback() {
                override fun onCaptureSuccess(image: ImageProxy) {
                    val rotation = image.imageInfo.rotationDegrees
                    val bitmap = try {
                        image.toBitmap()
                    } catch (e: Exception) {
                        image.close(); onError("Image illisible : ${e.message}"); return
                    }
                    image.close()
                    runInBackground {
                        try {
                            val upright = rotate(bitmap, rotation)
                            val cropped = cropToFrame(upright, viewWidth, viewHeight, frame)
                            ContextCompat.getMainExecutor(context).execute { onResult(cropped) }
                        } catch (e: Throwable) {
                            ContextCompat.getMainExecutor(context).execute { onError("Traitement de l'image impossible.") }
                        }
                    }
                }

                override fun onError(exception: ImageCaptureException) {
                    onError("Capture impossible : ${exception.message ?: "erreur caméra"}")
                }
            },
        )
    }

    fun unbind() {
        runCatching { provider?.unbindAll() }
        camera = null
    }

    @Volatile
    private var released = false

    fun release() {
        released = true
        unbind()
        analysisExecutor.shutdown()
        runCatching { liveRecognizer.close() }
    }

    /** Exécute un traitement en arrière-plan ; s'il est trop tard (écran fermé), utilise un thread dédié. */
    private fun runInBackground(block: () -> Unit) {
        try {
            if (!analysisExecutor.isShutdown) { analysisExecutor.execute(block); return }
        } catch (_: java.util.concurrent.RejectedExecutionException) {
        }
        Thread(block, "periscan-capture").start()
    }

    private inner class LiveAnalyzer(
        private val labelAnalyzer: LabelAnalyzer,
        private val onLive: (LabelAnalysis, Int) -> Unit,
    ) : ImageAnalysis.Analyzer {
        private var last = 0L

        @OptIn(ExperimentalGetImage::class)
        override fun analyze(image: ImageProxy) {
            val now = SystemClock.elapsedRealtime()
            val media = image.image
            if (now - last < 550 || media == null) { image.close(); return }
            last = now
            val input = InputImage.fromMediaImage(media, image.imageInfo.rotationDegrees)
            // Les rappels ML Kit s'exécutent sur le thread principal (jamais sur un exécuteur arrêté).
            liveRecognizer.process(input)
                .addOnSuccessListener { text ->
                    if (released) return@addOnSuccessListener
                    val ordered = TextRecognizerEngine.toOrderedText(text)
                    val result = labelAnalyzer.analyze(ordered)
                    val lines = text.textBlocks.sumOf { it.lines.size }
                    onLive(result, lines)
                }
                .addOnCompleteListener { image.close() }
        }
    }

    companion object {
        fun rotate(src: Bitmap, degrees: Int): Bitmap {
            if (degrees % 360 == 0) return src
            val m = Matrix().apply { postRotate(degrees.toFloat()) }
            return Bitmap.createBitmap(src, 0, 0, src.width, src.height, m, true)
        }

        /**
         * La prévisualisation est en mode « remplir et centrer » : on calcule la partie de
         * l'image réellement visible, puis la zone de cadrage (avec une petite marge).
         */
        fun cropToFrame(src: Bitmap, viewW: Int, viewH: Int, frame: ScanFrame): Bitmap {
            if (viewW <= 0 || viewH <= 0) return src
            val scale = maxOf(viewW.toFloat() / src.width, viewH.toFloat() / src.height)
            val frameW = (viewW * frame.widthFraction / scale * 1.08f).coerceAtMost(src.width.toFloat())
            val frameH = (viewH * frame.heightFraction / scale * 1.12f).coerceAtMost(src.height.toFloat())
            val left = ((src.width - frameW) / 2f).toInt().coerceIn(0, src.width - 1)
            // Partie visible de l'image (remplir et centrer), puis centre du cadre dans cette partie.
            val visibleH = viewH / scale
            val visibleTop = (src.height - visibleH) / 2f
            val centerY = visibleTop + visibleH * frame.centerYFraction
            val top = (centerY - frameH / 2f).toInt().coerceIn(0, src.height - 1)
            val w = frameW.toInt().coerceIn(1, src.width - left)
            val h = frameH.toInt().coerceIn(1, src.height - top)
            return Bitmap.createBitmap(src, left, top, w, h)
        }
    }
}
