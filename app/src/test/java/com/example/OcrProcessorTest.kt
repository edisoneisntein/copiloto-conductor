package com.example

import com.example.ocr.OcrProcessor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Regresión del bucle de realimentación OCR: la captura no debe contener
 * texto de nuestra propia tarjeta flotante ni de la pantalla Registros.
 */
class OcrProcessorTest {

    private val processor = OcrProcessor()

    @Test
    fun `detecta captura contaminada por la propia app`() {
        val contaminated = """
            INDRIVE PARCIAL VENCIDA
            Mejor fila: COL$180.00
            Recog. 1.5km Viaje N/Dkm
            [INDRIVE] OCR (255ms) DATOS INSUFICIENTES tarifa=COL$180.0
            Control Reglas Prueba Registros HONOR
        """.trimIndent()

        assertTrue(processor.isSelfUiCapture(contaminated))
    }

    @Test
    fun `acepta captura real de inDrive sin marcas propias`() {
        val real = """
            ~1,5 km
            COL$12,000
            Diana Carolina
            Tv. 22 # 25D-5
            Aceptar por COL$12,000
            Ofrece tu tarifa
            COL$13,200
        """.trimIndent()

        assertFalse(processor.isSelfUiCapture(real))
    }

    @Test
    fun `valida rangos de tarifa y distancia`() {
        assertTrue(processor.isValidFare(8_000.0))
        assertFalse(processor.isValidFare(180.0))
        assertFalse(processor.isValidFare(200_000.0))
        assertTrue(processor.isValidDistanceKm(2.2))
        assertFalse(processor.isValidDistanceKm(0.05))
        assertFalse(processor.isValidDistanceKm(80.0))
    }

    @Test
    fun `detecta captura duplicada en menos de un segundo`() {
        assertTrue(processor.isDuplicateCapture("mismo texto", "mismo texto", 1_000L, 1_500L))
        assertFalse(processor.isDuplicateCapture("mismo texto", "mismo texto", 1_000L, 2_100L))
        assertFalse(processor.isDuplicateCapture("otro", "mismo texto", 1_000L, 1_500L))
        assertFalse(processor.isDuplicateCapture("mismo texto", null, 1_000L, 1_500L))
    }

    @Test
    fun `elimina lineas del overlay sin tocar los datos reales`() {
        val mixed = listOf(
            "Recog. 1.5km Viaje N/Dkm",
            "Recog. 0.5km Viaje 0.5km",
            "Total 1.Okm",
            "Tarifa COL$12.000",
            "Neta COL$12.337",
            "Rkm COL$12.095/ km",
            "~1,5 km",
            "COL$12,000",
            "Aceptar por COL$12,000",
            "Confianza Media (65%)"
        )

        assertEquals(
            listOf("~1,5 km", "COL$12,000", "Aceptar por COL$12,000"),
            processor.filterSelfUiLines(mixed)
        )
    }
}
