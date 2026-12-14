package com.example

import com.example.model.CaptureSource
import com.example.model.ConfidenceLevel
import com.example.model.OfferData
import com.example.model.OfferStatus
import com.example.model.ProfitabilityRules
import com.example.model.RidePlatform
import com.example.profitability.ComparisonDecision
import com.example.profitability.OfferComparisonEngine
import com.example.profitability.ProfitabilityVerdict
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Pruebas unitarias obligatorias del comparador multiplataforma (Uber vs inDrive) y ofertas vencidas.
 */
class OfferComparisonEngineTest {

    private lateinit var engine: OfferComparisonEngine
    private lateinit var rules: ProfitabilityRules

    @Before
    fun setUp() {
        engine = OfferComparisonEngine()
        rules = ProfitabilityRules() // Chevrolet Tracker 2014 1.8 (COP), maxOfferAgeSeconds = 30
    }

    @Test
    fun `prioritizes higher net profit per minute over higher gross fare and exposes both evaluations`() {
        val now = 1_700_000_000_000L
        // Uber: mayor tarifa bruta ($18.500), D=8.0km (C=5.200, G=13.300), tiempo=20+3=23 min -> G/min = $578,26/min
        val uberOffer = buildOffer(
            platform = "Uber Driver",
            fare = 18_500.0,
            pickupKm = 1.2,
            tripKm = 6.8,
            minutes = 20,
            timestampMillis = now - 5_000L
        )
        // inDrive: menor tarifa bruta ($16.500), D=5.2km (C=3.380, G=13.120), tiempo=14+3=17 min -> G/min = $771,76/min
        val inDriveOffer = buildOffer(
            platform = "inDrive",
            fare = 16_500.0,
            pickupKm = 0.8,
            tripKm = 4.4,
            minutes = 14,
            timestampMillis = now - 2_000L
        )

        val comparison = engine.comparePair(uberOffer, inDriveOffer, rules, now)

        assertEquals(ComparisonDecision.RECOMMEND_INDRIVE, comparison.decision)
        assertEquals(RidePlatform.INDRIVE, comparison.winnerPlatform)
        assertNotNull(comparison.uberSnapshot)
        assertNotNull(comparison.inDriveSnapshot)
        assertEquals(ProfitabilityVerdict.RENTABLE, comparison.uberEvaluation?.verdict)
        assertEquals(ProfitabilityVerdict.RENTABLE, comparison.inDriveEvaluation?.verdict)
        assertTrue(comparison.netPerMinuteAdvantage!! > 150.0)
        assertEquals(0, comparison.expiredOffersExcludedCount)
    }

    @Test
    fun `excludes expired offer older than maxOfferAgeSeconds and marks it VENCIDA`() {
        val now = 1_700_000_100_000L
        // Oferta inDrive vencida hace 45 segundos (> maxOfferAgeSeconds = 30s)
        val expiredInDrive = buildOffer(
            platform = "inDrive",
            fare = 24_000.0,
            pickupKm = 0.7,
            tripKm = 4.3,
            minutes = 12,
            timestampMillis = now - 45_000L
        )
        // Oferta Uber vigente hace 4 segundos
        val activeUber = buildOffer(
            platform = "Uber Driver",
            fare = 18_000.0,
            pickupKm = 1.2,
            tripKm = 6.8,
            minutes = 20,
            timestampMillis = now - 4_000L
        )

        val comparison = engine.comparePair(activeUber, expiredInDrive, rules, now)

        assertTrue(comparison.inDriveSnapshot!!.isExpired)
        assertEquals(OfferStatus.VENCIDA, comparison.inDriveSnapshot!!.offer.status)
        assertFalse(comparison.uberSnapshot!!.isExpired)
        assertEquals(1, comparison.expiredOffersExcludedCount)
        assertEquals(ComparisonDecision.RECOMMEND_UBER, comparison.decision)
        assertEquals(RidePlatform.UBER, comparison.winnerPlatform)
    }

    @Test
    fun `returns INSUFFICIENT_DATA when both offers are expired`() {
        val now = 1_700_000_200_000L
        val oldUber = buildOffer("Uber Driver", 18_500.0, 1.0, 6.0, 18, now - 60_000L)
        val oldInDrive = buildOffer("inDrive", 17_000.0, 0.9, 5.0, 15, now - 50_000L)

        val comparison = engine.comparePair(oldUber, oldInDrive, rules, now)

        assertEquals(ComparisonDecision.INSUFFICIENT_DATA, comparison.decision)
        assertNull(comparison.winnerPlatform)
        assertEquals(2, comparison.expiredOffersExcludedCount)
    }

    @Test
    fun `returns BOTH_UNPROFITABLE when neither offer meets minimum profitability rules`() {
        val now = 1_700_000_000_000L
        val badUber = buildOffer("Uber Driver", 7_000.0, 4.0, 7.0, 28, now - 3_000L)
        val badInDrive = buildOffer("inDrive", 6_500.0, 3.5, 6.5, 25, now - 1_000L)

        val comparison = engine.comparePair(badUber, badInDrive, rules, now)

        assertEquals(ComparisonDecision.BOTH_UNPROFITABLE, comparison.decision)
        assertNull(comparison.winnerPlatform)
    }

    @Test
    fun `returns INSUFFICIENT_DATA when both active offers lack required distance fields`() {
        val now = 1_700_000_000_000L
        val incompleteUber = buildOffer("Uber Driver", 18_000.0, null, 6.0, 16, now - 2_000L)
        val incompleteInDrive = buildOffer("inDrive", 16_000.0, null, 5.0, 14, now - 1_000L)

        val comparison = engine.comparePair(incompleteUber, incompleteInDrive, rules, now)

        assertEquals(ComparisonDecision.INSUFFICIENT_DATA, comparison.decision)
        assertNull(comparison.winnerPlatform)
    }

    @Test
    fun `maximizes income by net per minute even when winner is only REGULAR`() {
        val now = 1_700_000_000_000L
        // Uber es RENTABLE estricto pero rinde menos por minuto.
        val uber = buildOffer("Uber Driver", 16_000.0, 1.2, 6.8, 10, now - 5_000L)
        // inDrive es REGULAR (recogida 2,8 km supera levemente 2,5) pero rinde más por minuto.
        val inDrive = buildOffer("inDrive", 18_000.0, 2.8, 3.0, 10, now - 2_000L)

        val comparison = engine.comparePair(uber, inDrive, rules, now)

        assertEquals(ProfitabilityVerdict.RENTABLE, comparison.uberEvaluation!!.verdict)
        assertEquals(ProfitabilityVerdict.REGULAR, comparison.inDriveEvaluation!!.verdict)
        assertEquals(ComparisonDecision.RECOMMEND_INDRIVE, comparison.decision)
        assertTrue(comparison.inDriveEvaluation!!.netProfitPerMinute!! > comparison.uberEvaluation!!.netProfitPerMinute!!)
        assertTrue(comparison.netPerMinuteAdvantage!! > 200.0)
    }

    @Test
    fun `excludes inDrive list preview so complete detail offer stays comparable`() {
        val now = 1_700_000_000_000L
        val completeInDrive = buildOffer("inDrive", 18_000.0, 1.0, 6.0, 15, now - 10_000L)
        val listPreview = completeInDrive.copy(
            isListPreview = true,
            timestampMillis = now - 1_000L,
            tripDistanceKm = null,
            estimatedMinutes = null
        )
        val uber = buildOffer("Uber Driver", 17_000.0, 1.0, 7.0, 15, now - 3_000L)

        val comparison = engine.compareOffers(listOf(uber, completeInDrive, listPreview), rules, now)!!

        assertEquals(false, comparison.inDriveSnapshot!!.offer.isListPreview)
        assertEquals(18_000.0, comparison.inDriveSnapshot!!.offer.offeredFare!!, 0.01)
        assertEquals(ComparisonDecision.RECOMMEND_INDRIVE, comparison.decision)
    }

    private fun buildOffer(
        platform: String,
        fare: Double?,
        pickupKm: Double?,
        tripKm: Double?,
        minutes: Int?,
        timestampMillis: Long
    ): OfferData = OfferData(
        platform = platform,
        offeredFare = fare,
        currencySymbol = "$",
        pickupDistanceKm = pickupKm,
        tripDistanceKm = tripKm,
        estimatedMinutes = minutes,
        origin = null,
        destination = null,
        timestampMillis = timestampMillis,
        confidenceScore = 0.90f,
        confidenceLevel = ConfidenceLevel.ALTA,
        captureSource = CaptureSource.ACCESSIBILITY,
        rawText = ""
    )
}
