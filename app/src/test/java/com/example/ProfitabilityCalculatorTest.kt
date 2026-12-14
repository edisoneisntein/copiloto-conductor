package com.example

import com.example.model.CaptureSource
import com.example.model.ConfidenceLevel
import com.example.model.OfferData
import com.example.model.ProfitabilityRules
import com.example.profitability.DestinationConvenience
import com.example.profitability.ProfitabilityCalculator
import com.example.profitability.ProfitabilityVerdict
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Pruebas unitarias obligatorias del motor económico (Chevrolet Tracker 2014 1.8 - COP):
 * - Cálculo de costos (C = D * 650)
 * - Ganancia neta (G = tarifa - C) y deducción única opcional sin doble descuento
 * - Rentabilidad por kilómetro (Rkm = G / D) y protección ante división por cero / negativos
 * - Rentabilidad por hora con buffer +3 min (Rh = G / ((tiempo + 3)/60)) y margen neto M
 * - Clasificación económica estricta (RENTABLE, REGULAR, NO_RENTABLE, DATOS_INSUFICIENTES)
 */
class ProfitabilityCalculatorTest {

    private lateinit var calculator: ProfitabilityCalculator
    private lateinit var trackerRules: ProfitabilityRules

    @Before
    fun setUp() {
        calculator = ProfitabilityCalculator()
        // Parámetros base Chevrolet Tracker 2014 1.8 en COP:
        // costo $650/km, bruto mín $1.500/km, neto objetivo $14.000/h, seguridad +3 min, recogida máx 2.5 km / 8 min
        trackerRules = ProfitabilityRules()
    }

    @Test
    fun `calculates exact cost, net profit, Rkm, Rh with 3min buffer and margin M in under 3s`() {
        // Tarifa $18.500, recogida 1.2 km (4 min), viaje 6.8 km (16 min) -> D = 8.0 km, tiempo = 20 min, efectivo = 23 min
        // C = 8.0 * 650 = 5.200
        // G = 18.500 - 5.200 = 13.300
        // Rkm = 13.300 / 8.0 = 1.662,5
        // Rh = 13.300 / (23 / 60) = 34.695,65
        // M = (13.300 / 18.500) * 100 = 71.89%
        val offer = buildOffer(
            fare = 18_500.0,
            pickupKm = 1.2,
            tripKm = 6.8,
            pickupMin = 4,
            tripMin = 16
        )

        val eval = calculator.evaluate(offer, trackerRules)

        assertEquals(ProfitabilityVerdict.RENTABLE, eval.verdict)
        assertEquals(8.0, eval.totalDistanceKm!!, 0.001)
        assertEquals(23, eval.effectiveTimeMinutes)
        assertEquals(5_200.0, eval.estimatedOperatingCost!!, 0.01)
        assertEquals(13_300.0, eval.netProfit!!, 0.01)
        assertEquals(2_312.5, eval.grossFarePerKm!!, 0.01)
        assertEquals(1_662.5, eval.netProfitPerKm!!, 0.01)
        assertEquals(13_300.0 / (23.0 / 60.0), eval.projectedNetHourlyRate!!, 0.05)
        assertEquals((13_300.0 / 18_500.0) * 100.0, eval.netMarginPercent!!, 0.05)
        assertEquals(13_300.0 / 23.0, eval.netProfitPerMinute!!, 0.05)
        assertTrue(eval.evaluationTimeMicros < 3_000_000L)
    }

    @Test
    fun `applies optional platform deduction only once without double deducting`() {
        val rulesWithDeduction = trackerRules.copy(platformDeductionPercent = 10.0)
        // Tarifa $20.000 -> deducción 10% = $2.000 -> tarifa efectiva = $18.000
        // D = 10.0 km -> C = 6.500 -> G = 18.000 - 6.500 = 11.500 (nunca 18.000 * 0.9)
        val offer = buildOffer(
            fare = 20_000.0,
            pickupKm = 2.0,
            tripKm = 8.0,
            pickupMin = 5,
            tripMin = 22
        )

        val eval = calculator.evaluate(offer, rulesWithDeduction)

        assertEquals(2_000.0, eval.deductionAmount!!, 0.01)
        assertEquals(18_000.0, eval.effectiveDriverFare!!, 0.01)
        assertEquals(6_500.0, eval.estimatedOperatingCost!!, 0.01)
        assertEquals(11_500.0, eval.netProfit!!, 0.01)
        assertEquals(1_150.0, eval.netProfitPerKm!!, 0.01)
    }

    @Test
    fun `classifies borderline offer with one mild miss as REGULAR`() {
        // D = 10 km, tarifa = $14.000 -> bruto/km = $1.400 (entre 80% y 100% de $1.500)
        // C = 6.500, G = 7.500, tiempo = 20 + 3 = 23 min -> Rh = $19.565/h (>= $14.000/h OK), recogida = 1.5 km OK
        val offer = buildOffer(
            fare = 14_000.0,
            pickupKm = 1.5,
            tripKm = 8.5,
            pickupMin = 4,
            tripMin = 16
        )

        val eval = calculator.evaluate(offer, trackerRules)

        assertEquals(ProfitabilityVerdict.REGULAR, eval.verdict)
        assertEquals(false, eval.passedMinGrossPerKm)
        assertEquals(true, eval.passedTargetNetPerHour)
        assertEquals(true, eval.passedStrictPickup)
    }

    @Test
    fun `classifies low fare or excessive pickup distance as NO_RENTABLE`() {
        // Tarifa $6.500, D = 10 km -> C = $6.500 -> G = $0, recogida 3.8 km (> 2.5 km)
        val offer = buildOffer(
            fare = 6_500.0,
            pickupKm = 3.8,
            tripKm = 6.2,
            pickupMin = 9,
            tripMin = 18
        )

        val eval = calculator.evaluate(offer, trackerRules)

        assertEquals(ProfitabilityVerdict.NO_RENTABLE, eval.verdict)
        assertEquals(0.0, eval.netProfit!!, 0.01)
        assertEquals(false, eval.passedStrictPickup)
    }

    @Test
    fun `never classifies incomplete offer or zero-negative values as RENTABLE`() {
        val missingPickup = buildOffer(
            fare = 25_000.0,
            pickupKm = null,
            tripKm = 6.0,
            pickupMin = null,
            tripMin = 15
        )
        val evalMissing = calculator.evaluate(missingPickup, trackerRules)
        assertEquals(ProfitabilityVerdict.DATOS_INSUFICIENTES, evalMissing.verdict)
        assertNull(evalMissing.totalDistanceKm)
        assertNull(evalMissing.netProfit)
        assertNull(evalMissing.netProfitPerKm)

        // División por cero y negativos protegidos
        val invalidZero = buildOffer(
            fare = -5_000.0,
            pickupKm = 0.0,
            tripKm = 0.0,
            pickupMin = 0,
            tripMin = 0
        )
        val evalZero = calculator.evaluate(invalidZero, trackerRules)
        assertEquals(ProfitabilityVerdict.DATOS_INSUFICIENTES, evalZero.verdict)
        assertNull(evalZero.grossFarePerKm)
        assertNull(evalZero.projectedNetHourlyRate)
    }

    @Test
    fun `downgrades low-confidence OCR capture to DATOS_INSUFICIENTES`() {
        val lowConfidenceOcr = buildOffer(
            fare = 22_000.0,
            pickupKm = 1.0,
            tripKm = 6.0,
            pickupMin = 3,
            tripMin = 14,
            source = CaptureSource.OCR,
            confidence = 0.30f // menor que minOcrConfidence (0.45f)
        )

        val eval = calculator.evaluate(lowConfidenceOcr, trackerRules)

        assertEquals(ProfitabilityVerdict.DATOS_INSUFICIENTES, eval.verdict)
    }

    @Test
    fun `downgrades offer heading to avoided destination zone from RENTABLE to REGULAR`() {
        val rulesWithZones = trackerRules.copy(
            avoidedDestinationZones = "Soacha, Zona Industrial Sur"
        )
        val offer = buildOffer(
            fare = 24_000.0,
            pickupKm = 1.2,
            tripKm = 7.8,
            pickupMin = 4,
            tripMin = 18,
            destination = "Zona Industrial Sur, Bodega 4"
        )

        val eval = calculator.evaluate(offer, rulesWithZones)

        assertEquals(DestinationConvenience.DESFAVORABLE, eval.destinationConvenience)
        assertEquals(ProfitabilityVerdict.REGULAR, eval.verdict)
    }

    @Test
    fun `rejects absurd Rkm or Rh values such as 300000 and marks parse error`() {
        // Caso absurdo: tarifa $600.000 en 2.0 km -> Rkm ~ 300.000/km (debe descartarse)
        val absurdRkmOffer = buildOffer(
            fare = 605_000.0,
            pickupKm = 1.0,
            tripKm = 1.0,
            pickupMin = 2,
            tripMin = 4
        )
        val rkmEval = calculator.evaluate(absurdRkmOffer, trackerRules)
        assertTrue(rkmEval.isParseError)
        assertEquals(ProfitabilityVerdict.DATOS_INSUFICIENTES, rkmEval.verdict)
        assertNull(rkmEval.netProfitPerKm)
        assertNull(rkmEval.projectedNetHourlyRate)

        // Caso absurdo: Rh ~ 311.297/h (ej. tarifa $32.000 en 3 min + 3 min buffer = 6 min -> $310.000/h)
        val absurdRhOffer = buildOffer(
            fare = 34_000.0,
            pickupKm = 1.0,
            tripKm = 1.0,
            pickupMin = 1,
            tripMin = 2
        )
        val rhEval = calculator.evaluate(absurdRhOffer, trackerRules)
        assertTrue(rhEval.isParseError)
        assertEquals(ProfitabilityVerdict.DATOS_INSUFICIENTES, rhEval.verdict)
        assertNull(rhEval.projectedNetHourlyRate)

        // Caso distancia total imposible (< 0,3 km)
        val tinyDistanceOffer = buildOffer(
            fare = 8_000.0,
            pickupKm = 0.1,
            tripKm = 0.1,
            pickupMin = 1,
            tripMin = 1
        )
        val tinyEval = calculator.evaluate(tinyDistanceOffer, trackerRules)
        assertTrue(tinyEval.isParseError)
        assertEquals(ProfitabilityVerdict.DATOS_INSUFICIENTES, tinyEval.verdict)
        assertNull(tinyEval.totalDistanceKm)
    }

    @Test
    fun `evaluates inDrive list rows honestly without marking RENTABLE and ranks best pickup first`() {
        val parser = com.example.parser.OfferParser()
        val listText = """
            ~2,2 km
            COL$8,000
            Cl. 18a # 35-41
            ~2,5 km
            COL$11,400
            Precio justo
            Cra. 11a # 46C-28
            COL$11,800
            COL$8,900
            ~4,2 km
            COL$10,400
        """.trimIndent()

        val parsed = parser.parseInDriveScreen(listText, CaptureSource.ACCESSIBILITY)
        val ranked = calculator.evaluateAndRankInDriveList(parsed.offers, trackerRules)

        assertEquals(5, ranked.size)
        // Ninguna fila de lista puede clasificarse como RENTABLE porque falta la distancia del viaje
        assertTrue(ranked.all { it.verdict == ProfitabilityVerdict.DATOS_INSUFICIENTES })
        assertTrue(ranked.all { !it.isParseError })

        // La mejor fila debe cumplir el límite de recogida (<= 2,5 km): COL$11,400 (~2,5 km -> $4.560/km recogida) > COL$8,000 (~2,2 km -> $3.636/km recogida)
        assertEquals(11_400.0, ranked[0].offer.offeredFare!!, 0.01)
        assertEquals(true, ranked[0].passedStrictPickup)
        assertEquals(8_000.0, ranked[1].offer.offeredFare!!, 0.01)
        assertEquals(true, ranked[1].passedStrictPickup)

        // La fila de ~4,2 km excede el límite estricto de 2,5 km
        val farRow = ranked.first { it.offer.offeredFare == 10_400.0 }
        assertEquals(false, farRow.passedStrictPickup)
    }

    @Test
    fun `compares minimum per km against effective fare after commission`() {
        val rulesWithDeduction = trackerRules.copy(platformDeductionPercent = 20.0)
        // $18.000 en 10 km => bruto $1.800/km, efectivo $1.440/km (< mín $1.500)
        val offer = buildOffer(
            fare = 18_000.0,
            pickupKm = 1.0,
            tripKm = 9.0,
            pickupMin = 4,
            tripMin = 16
        )

        val eval = calculator.evaluate(offer, rulesWithDeduction)

        assertEquals(1_800.0, eval.grossFarePerKm!!, 0.01)
        assertEquals(1_440.0, eval.effectiveFarePerKm!!, 0.01)
        assertEquals(false, eval.passedMinGrossPerKm)
        assertEquals(ProfitabilityVerdict.REGULAR, eval.verdict)
    }

    @Test
    fun `severe pickup time fail derives from configured safety buffer`() {
        val rulesWithLongBuffer = trackerRules.copy(safetyBufferMinutes = 10)
        // Recogida 15 min: supera el máximo (8) pero NO el umbral severo 8 + 10 = 18.
        val offer = buildOffer(
            fare = 30_000.0,
            pickupKm = 1.5,
            tripKm = 8.5,
            pickupMin = 15,
            tripMin = 15
        )

        val eval = calculator.evaluate(offer, rulesWithLongBuffer)

        assertEquals(40, eval.effectiveTimeMinutes)
        assertEquals(false, eval.passedStrictPickup)
        assertEquals(ProfitabilityVerdict.REGULAR, eval.verdict)
    }

    @Test
    fun `discards absurd partial list row and ranks honest estimate above it`() {
        val absurdRow = OfferData(
            platform = "inDrive",
            offeredFare = 100_000.0,
            currencySymbol = "COL$",
            pickupDistanceKm = 2.2,
            tripDistanceKm = null,
            pickupTimeMinutes = null,
            tripTimeMinutes = null,
            estimatedMinutes = null,
            origin = "Cl. 18a # 35-41",
            destination = null,
            timestampMillis = 1_700_000_000_000L,
            confidenceScore = 0.90f,
            confidenceLevel = ConfidenceLevel.ALTA,
            captureSource = CaptureSource.ACCESSIBILITY,
            rawText = "",
            isListPreview = true
        )
        val honestRow = absurdRow.copy(offeredFare = 8_000.0)

        val ranked = calculator.evaluateAndRankInDriveList(listOf(absurdRow, honestRow), trackerRules)

        assertEquals(2, ranked.size)
        assertEquals(8_000.0, ranked.first().offer.offeredFare!!, 0.01)
        val rejected = ranked.first { it.offer.offeredFare == 100_000.0 }
        assertNull(rejected.grossFarePerPickupKm)
        assertNull(rejected.estimatedNetPerPickupKm)
    }

    @Test
    fun `list ranking uses estimated net per pickup km clearly separated from gross`() {
        val parser = com.example.parser.OfferParser()
        val listText = """
            ~2,2 km
            COL$8,000
            Cl. 18a # 35-41
            ~2,5 km
            COL$11,400
            Precio justo
            Cra. 11a # 46C-28
        """.trimIndent()

        val parsed = parser.parseInDriveScreen(listText, CaptureSource.ACCESSIBILITY)
        val ranked = calculator.evaluateAndRankInDriveList(parsed.offers, trackerRules)

        assertEquals(11_400.0, ranked.first().offer.offeredFare!!, 0.01)
        assertEquals(4_560.0, ranked.first().grossFarePerPickupKm!!, 0.01)
        assertEquals((11_400.0 - 650.0 * 2.5) / 2.5, ranked.first().estimatedNetPerPickupKm!!, 0.01)
        assertEquals(11_400.0 / 1_500.0, ranked.first().maxProfitablePickupKm!!, 0.01)
        assertTrue(ranked.all { it.verdict == ProfitabilityVerdict.DATOS_INSUFICIENTES })
    }

    @Test
    fun `aplica piso absoluto de ganancia aunque el Rkm sea alto`() {
        // 1 km, $4.000 => bruto $4.000/km (OK), Rkm $3.350/km (alto), pero G=$3.350 < piso $3.500.
        val offer = buildOffer(
            fare = 4_000.0,
            pickupKm = 0.5,
            tripKm = 0.5,
            pickupMin = 4,
            tripMin = 6
        )

        val eval = calculator.evaluate(offer, trackerRules)

        assertEquals(true, eval.passedMinGrossPerKm)
        assertEquals(3_350.0, eval.netProfit!!, 0.01)
        assertEquals(ProfitabilityVerdict.REGULAR, eval.verdict)
        assertTrue(eval.reasons.any { it.contains("piso absoluto") })
    }

    @Test
    fun `distinguishes exceeded pickup distance from exceeded pickup time in reasons`() {
        // Distancia 1,5 km cumple (máx 2,5); tiempo 12 min excede (máx 8).
        val offer = buildOffer(
            fare = 18_000.0,
            pickupKm = 1.5,
            tripKm = 6.5,
            pickupMin = 12,
            tripMin = 18
        )

        val eval = calculator.evaluate(offer, trackerRules)

        assertEquals(false, eval.passedStrictPickup)
        assertTrue(eval.reasons.any { it.contains("Recogida distancia OK") })
        assertTrue(eval.reasons.any { it.contains("Recogida tiempo EXCEDE") })
        assertTrue(eval.reasons.none { it.contains("Excede límite estricto recogida: 1.50") })
    }

    private fun buildOffer(
        fare: Double?,
        pickupKm: Double?,
        tripKm: Double?,
        pickupMin: Int?,
        tripMin: Int?,
        destination: String? = null,
        source: CaptureSource = CaptureSource.ACCESSIBILITY,
        confidence: Float = 0.90f
    ): OfferData {
        val totalMin = when {
            pickupMin != null && tripMin != null -> pickupMin + tripMin
            else -> tripMin ?: pickupMin
        }
        return OfferData(
            platform = "Uber Driver",
            offeredFare = fare,
            currencySymbol = "$",
            pickupDistanceKm = pickupKm,
            tripDistanceKm = tripKm,
            pickupTimeMinutes = pickupMin,
            tripTimeMinutes = tripMin,
            estimatedMinutes = totalMin,
            origin = null,
            destination = destination,
            timestampMillis = 1_700_000_000_000L,
            confidenceScore = confidence,
            confidenceLevel = if (confidence >= 0.75f) ConfidenceLevel.ALTA else ConfidenceLevel.BAJA,
            captureSource = source,
            rawText = ""
        )
    }
}
