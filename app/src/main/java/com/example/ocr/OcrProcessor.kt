package com.example.ocr

import android.graphics.Bitmap
import android.graphics.Rect
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

data class OcrResult(
    val fullText: String,
    val lines: List<String>,
    val blockCount: Int,
    val processingTimeMs: Long
)

/**
 * Procesador OCR local basado en Google ML Kit Text Recognition (modelo Latino integrado offline).
 * Recicla siempre el Bitmap recibido tras completar la lectura para no retener imágenes en memoria ni disco.
 */
class OcrProcessor {

    companion object {
        /**
         * Textos que sólo pueden venir de NUESTRA propia UI (overlay flotante o pantalla Registros).
         * Si aparecen en una captura, ésta está contaminada por la app y debe descartarse.
         */
        private val SELF_UI_MARKERS = listOf(
            "copiloto conductor", "activar lector", "detener lector",
            "eventos y errores", "ofertas (", "mejor fila:", " lista indrive: viaje no visible",
            "recog. ", "viaje n/dkm", "total n/dkm", "tarifa col$", "neta n/d",
            "rkm -/km", "rh -/h", "confianza media", "confianza ",
            "ocr único", "ocr unico", "[indrive] ocr", "[uber] ocr",
            "ventana de indrive sin texto", "solicitando captura ocr",
            "control reglas prueba registros honor", "copiar registro", "limpiar registro"
        )

        /** Líneas propias que se eliminan aunque la captura tenga también datos reales de la app de transporte. */
        private val SELF_LINE_EXACT_MARKERS = listOf(
            "recog. ", "viaje ", "total ", "tarifa col$", "neta col$", "neta n/d",
            "rkm ", "rh ", "confianza ", "ocr único", "ocr unico",
            "mejor fila:", "eventos y errores", "ofertas (",
            "datos insuficientes", "no rentable", "rentable", "vigente", "vencida"
        )
    }

    /** true cuando la captura contiene suficiente texto de nuestra propia interfaz como para ser inútil. */
    fun isSelfUiCapture(text: String): Boolean {
        if (text.isBlank()) return false
        val lower = text.lowercase()
        return SELF_UI_MARKERS.count { lower.contains(it) } >= 2
    }

    /** Elimina líneas que sólo pueden venir de nuestro overlay o de la pantalla Registros. */
    internal fun filterSelfUiLines(lines: List<String>): List<String> =
        lines.filterNot { line ->
            val low = line.lowercase()
            SELF_LINE_EXACT_MARKERS.any { low.contains(it) }
        }

    /** Rangos coherentes para Colombia: evita que "COL$180" se convierta en tarifa. */
    fun isValidFare(value: Double): Boolean = value.isFinite() && value in 4_000.0..150_000.0

    fun isValidDistanceKm(value: Double): Boolean = value.isFinite() && value in 0.1..60.0

    /** Detecta autolesión por repetición exacta en menos de 1 segundo. */
    internal fun isDuplicateCapture(
        text: String,
        lastText: String?,
        lastAtMillis: Long,
        nowMillis: Long
    ): Boolean = lastText != null && text == lastText && (nowMillis - lastAtMillis) in 0..1_000

    private val recognizer: TextRecognizer by lazy {
        TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    }

    suspend fun recognizeAndRecycle(
        bitmap: Bitmap,
        exclusionRects: List<Rect> = emptyList()
    ): Result<OcrResult> {
        val startMs = System.currentTimeMillis()
        return try {
            val image = InputImage.fromBitmap(bitmap, 0)
            val visionText = processInputImage(image)
            val orderedLines = extractOrderedLines(visionText, exclusionRects)
            val fullText = orderedLines.joinToString("\n")
            val elapsed = System.currentTimeMillis() - startMs
            Result.success(
                OcrResult(
                    fullText = fullText,
                    lines = orderedLines,
                    blockCount = visionText.textBlocks.size,
                    processingTimeMs = elapsed
                )
            )
        } catch (t: Throwable) {
            Result.failure(t)
        } finally {
            if (!bitmap.isRecycled) {
                bitmap.recycle()
            }
        }
    }

    private suspend fun processInputImage(image: InputImage): Text =
        suspendCancellableCoroutine { continuation ->
            recognizer.process(image)
                .addOnSuccessListener { result ->
                    if (continuation.isActive) {
                        continuation.resume(result)
                    }
                }
                .addOnFailureListener { error ->
                    if (continuation.isActive) {
                        continuation.resumeWithException(error)
                    }
                }
        }

    private fun extractOrderedLines(visionText: Text, exclusionRects: List<Rect>): List<String> {
        val allLines = visionText.textBlocks
            .flatMap { block -> block.lines }
            .filterNot { line ->
                val box = line.boundingBox
                box != null && exclusionRects.any { Rect.intersects(box, it) }
            }
            .sortedWith(
                compareBy<Text.Line>(
                    { (it.boundingBox?.top ?: 0) / 24 },
                    { it.boundingBox?.left ?: 0 }
                )
            )
            .map { it.text.trim() }
            .filter { it.isNotBlank() }
            .let { filterSelfUiLines(it) }

        return if (allLines.isNotEmpty()) {
            allLines
        } else {
            filterSelfUiLines(visionText.text.lines().map { it.trim() }.filter { it.isNotBlank() })
        }
    }

    fun close() {
        runCatching { recognizer.close() }
    }
}
