package com.example.parser

import com.example.model.CaptureSource
import com.example.model.ConfidenceLevel
import com.example.model.OfferCompleteness
import com.example.model.OfferData
import com.example.model.OfferStatus
import java.util.Locale
import kotlin.math.abs

enum class OfferChangeClassification {
    NEW_OFFER,
    UPDATED_OFFER,
    DUPLICATE_READING
}

/**
 * Orquestador y normalizador multiplataforma que enruta a UberOfferParser, InDriveOfferParser
 * e InDriveListParser, valida coherencia de valores numéricos antes del motor económico
 * y detecta lecturas duplicadas vs cambios reales.
 */
class OfferParser(
    private val uberOfferParser: UberOfferParser = UberOfferParser(),
    private val inDriveOfferParser: InDriveOfferParser = InDriveOfferParser(),
    private val inDriveListParser: InDriveListParser = InDriveListParser(inDriveOfferParser)
) {

    fun segmentInDriveNodes(nodes: List<ScreenTextNode>): List<String> {
        return inDriveListParser.segmentNodesIntoRows(nodes)
    }

    fun parseInDriveSegmentedRows(
        rowBlocks: List<String>,
        source: CaptureSource,
        timestampMillis: Long = System.currentTimeMillis()
    ): InDriveParseResult {
        val raw = inDriveListParser.parseSegmentedRows(rowBlocks, source, timestampMillis)
        return raw.copy(offers = raw.offers.map { validateBeforeEconomicEngine(it) })
    }

    fun parseInDriveScreen(
        rawText: String,
        source: CaptureSource,
        timestampMillis: Long = System.currentTimeMillis()
    ): InDriveParseResult {
        val raw = inDriveListParser.parseScreenText(rawText, source, timestampMillis)
        return raw.copy(offers = raw.offers.map { validateBeforeEconomicEngine(it) })
    }

    fun parse(
        rawText: String,
        source: CaptureSource,
        sourcePackage: String? = null,
        timestampMillis: Long = System.currentTimeMillis()
    ): OfferData {
        val cleanedRaw = rawText.trim()
        val detectedPlatform = detectPlatform(cleanedRaw, sourcePackage)

        if (cleanedRaw.isBlank()) {
            return OfferData(
                platform = detectedPlatform,
                offeredFare = null,
                currencySymbol = null,
                pickupDistanceKm = null,
                tripDistanceKm = null,
                pickupTimeMinutes = null,
                tripTimeMinutes = null,
                estimatedMinutes = null,
                origin = null,
                destination = null,
                timestampMillis = timestampMillis,
                confidenceScore = 0f,
                confidenceLevel = ConfidenceLevel.BAJA,
                captureSource = source,
                completeness = OfferCompleteness.INSUFICIENTE,
                status = OfferStatus.ACTIVA,
                rawText = "",
                parserDiagnostics = "Texto vacío: sin datos detectables."
            )
        }

        val rawParsed = when (detectedPlatform) {
            PLATFORM_UBER -> uberOfferParser.parse(cleanedRaw, source, timestampMillis)
            PLATFORM_INDRIVE -> {
                val listResult = inDriveListParser.parseScreenText(cleanedRaw, source, timestampMillis)
                if (listResult.screenMode == InDriveScreenMode.LIST && listResult.offers.isNotEmpty()) {
                    listResult.offers.first()
                } else {
                    listResult.offers.firstOrNull() ?: inDriveOfferParser.parse(cleanedRaw, source, timestampMillis)
                }
            }
            else -> uberOfferParser.parse(cleanedRaw, source, timestampMillis).copy(platform = PLATFORM_UNKNOWN)
        }

        return validateBeforeEconomicEngine(rawParsed)
    }

    /**
     * Valida los valores extraídos antes de enviarlos al motor económico:
     * descarta valores negativos, cero o fuera de rangos físicos reales.
     * Respeta el modo lista de inDrive (donde viaje y tiempos deben permanecer null).
     */
    private fun validateBeforeEconomicEngine(offer: OfferData): OfferData {
        val validFare = offer.offeredFare?.takeIf { it > 0.0 && it.isFinite() && it <= 50_000_000.0 }
        val validPickup = offer.pickupDistanceKm?.takeIf { it > 0.0 && it <= 150.0 }
        val validTrip = if (offer.isListPreview) {
            null
        } else {
            offer.tripDistanceKm?.takeIf { it > 0.0 && it <= 500.0 }
        }
        val validPickupMin = if (offer.isListPreview) null else offer.pickupTimeMinutes?.takeIf { it in 1..240 }
        val validTripMin = if (offer.isListPreview) null else offer.tripTimeMinutes?.takeIf { it in 1..600 }
        val validTotalMin = if (offer.isListPreview) {
            null
        } else {
            when {
                validPickupMin != null && validTripMin != null -> validPickupMin + validTripMin
                offer.estimatedMinutes != null && offer.estimatedMinutes in 1..600 -> offer.estimatedMinutes
                else -> validTripMin ?: validPickupMin
            }
        }

        val (score, level, completeness) = if (offer.isListPreview) {
            val listScore = when {
                validFare != null && validPickup != null && !offer.origin.isNullOrBlank() -> 0.58f
                validFare != null && validPickup != null -> 0.50f
                validFare != null -> 0.40f
                else -> 0.15f
            }
            val listLevel = if (listScore >= 0.45f) ConfidenceLevel.MEDIA else ConfidenceLevel.BAJA
            val listComp = if (validFare != null && validPickup != null) {
                OfferCompleteness.PARCIAL
            } else {
                OfferCompleteness.INSUFICIENTE
            }
            Triple(listScore, listLevel, listComp)
        } else {
            ParsingPrimitives.calculateConfidenceAndCompleteness(
                hasFare = validFare != null,
                hasPickupDistance = validPickup != null,
                hasTripDistance = validTrip != null,
                hasTime = validTotalMin != null,
                hasOrigin = !offer.origin.isNullOrBlank(),
                hasDestination = !offer.destination.isNullOrBlank()
            )
        }

        return offer.copy(
            offeredFare = validFare,
            pickupDistanceKm = validPickup,
            tripDistanceKm = validTrip,
            pickupTimeMinutes = validPickupMin,
            tripTimeMinutes = validTripMin,
            estimatedMinutes = validTotalMin,
            confidenceScore = score,
            confidenceLevel = level,
            completeness = completeness
        )
    }

    /**
     * Determina si una nueva lectura corresponde a una lectura duplicada idéntica,
     * una actualización de la oferta en curso o una oferta completamente nueva.
     */
    fun classifyOfferChange(
        previous: OfferData?,
        current: OfferData,
        duplicateWindowMs: Long
    ): OfferChangeClassification {
        if (previous == null) return OfferChangeClassification.NEW_OFFER
        if (previous.ridePlatform != current.ridePlatform) return OfferChangeClassification.NEW_OFFER

        val elapsed = abs(current.timestampMillis - previous.timestampMillis)
        val sameFare = nearlyEqual(previous.offeredFare, current.offeredFare, 0.01)
        val samePickup = nearlyEqual(previous.pickupDistanceKm, current.pickupDistanceKm, 0.05)
        val sameTrip = nearlyEqual(previous.tripDistanceKm, current.tripDistanceKm, 0.05)
        val sameTime = previous.totalTimeMinutes == current.totalTimeMinutes
        val sameRoute = previous.origin == current.origin && previous.destination == current.destination

        if (sameFare && samePickup && sameTrip && sameTime && elapsed <= duplicateWindowMs) {
            return OfferChangeClassification.DUPLICATE_READING
        }

        if (elapsed <= duplicateWindowMs * 3 && (sameRoute && previous.origin != null || (sameTrip && previous.tripDistanceKm != null && !sameFare))) {
            return OfferChangeClassification.UPDATED_OFFER
        }

        return OfferChangeClassification.NEW_OFFER
    }

    fun isLikelyOfferScreen(rawText: String, sourcePackage: String? = null): Boolean {
        val parsed = parse(rawText, CaptureSource.ACCESSIBILITY, sourcePackage)
        return parsed.hasMinimumOfferSignal()
    }

    fun detectPlatform(text: String, sourcePackage: String?): String {
        if (sourcePackage != null) {
            when {
                sourcePackage.startsWith("com.ubercab.driver", ignoreCase = true) -> return PLATFORM_UBER
                sourcePackage.startsWith("sinet.startup.inDriver", ignoreCase = true) -> return PLATFORM_INDRIVE
            }
        }
        val lower = text.lowercase(Locale.ROOT)
        return when {
            lower.contains("indrive") ||
                lower.contains("indriver") ||
                lower.contains("ofrecer tu tarifa") ||
                lower.contains("ofrece tu tarifa") ||
                lower.contains("pasajero ofrece") ||
                lower.contains("aceptar por") ||
                lower.contains("contraoferta") ||
                lower.contains("precio justo") ||
                lower.contains("col$") -> PLATFORM_INDRIVE
            lower.contains("uberx") ||
                lower.contains("uber comfort") ||
                lower.contains("uber flash") ||
                lower.contains("uber moto") ||
                lower.contains("uber black") ||
                lower.contains("uber priority") ||
                lower.contains("uber driver") ||
                Regex("\\buber\\b").containsMatchIn(lower) -> PLATFORM_UBER
            else -> PLATFORM_UNKNOWN
        }
    }

    private fun nearlyEqual(a: Double?, b: Double?, eps: Double): Boolean {
        if (a == null && b == null) return true
        if (a == null || b == null) return false
        return abs(a - b) <= eps
    }

    companion object {
        const val PLATFORM_UBER = "Uber Driver"
        const val PLATFORM_INDRIVE = "inDrive"
        const val PLATFORM_UNKNOWN = "No identificada"
    }
}
