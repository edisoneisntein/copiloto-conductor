package com.example.parser

import com.example.model.CaptureSource
import com.example.model.OfferData
import com.example.model.OfferStatus

/**
 * Parser dedicado exclusivamente a ofertas de Uber Driver (paquete de referencia: com.ubercab.driver).
 * Extrae tarifa principal (evitando confundir bonos +$ parciales), distancias, tiempos y direcciones.
 * Nunca inventa campos faltantes.
 */
class UberOfferParser {

    fun parse(
        rawText: String,
        source: CaptureSource,
        timestampMillis: Long = System.currentTimeMillis()
    ): OfferData {
        val lines = ParsingPrimitives.normalizeLines(rawText)
        val diagnostics = mutableListOf<String>()

        val moneyCandidates = ParsingPrimitives.extractMoneyCandidates(lines)
        val nonBonus = moneyCandidates.filterNot { it.isBonus }
        val pool = if (nonBonus.isNotEmpty()) nonBonus else moneyCandidates
        val selectedFare = pool.maxByOrNull { it.amount }

        if (selectedFare != null) {
            diagnostics += "Tarifa Uber: ${selectedFare.currency}${ParsingPrimitives.formatDouble(selectedFare.amount)}"
            if (moneyCandidates.size > 1) {
                diagnostics += "Importes vistos: ${moneyCandidates.size}"
            }
        } else {
            diagnostics += "Tarifa no detectada"
        }

        val distances = ParsingPrimitives.extractDistanceCandidates(lines)
        val (pickupKm, tripKm) = ParsingPrimitives.classifyDistances(distances, diagnostics)

        val times = ParsingPrimitives.extractTimeCandidates(lines)
        val parsedTimes = ParsingPrimitives.classifyTimes(times, diagnostics)

        val (origin, destination) = ParsingPrimitives.extractOriginAndDestination(lines)
        if (origin == null) diagnostics += "Origen no detectado"
        if (destination == null) diagnostics += "Destino no detectado"

        val (score, level, completeness) = ParsingPrimitives.calculateConfidenceAndCompleteness(
            hasFare = selectedFare != null,
            hasPickupDistance = pickupKm != null,
            hasTripDistance = tripKm != null,
            hasTime = parsedTimes.totalMinutes != null,
            hasOrigin = origin != null,
            hasDestination = destination != null
        )

        return OfferData(
            platform = OfferParser.PLATFORM_UBER,
            offeredFare = selectedFare?.amount,
            currencySymbol = selectedFare?.currency,
            pickupDistanceKm = pickupKm,
            tripDistanceKm = tripKm,
            pickupTimeMinutes = parsedTimes.pickupMinutes,
            tripTimeMinutes = parsedTimes.tripMinutes,
            estimatedMinutes = parsedTimes.totalMinutes,
            origin = origin,
            destination = destination,
            timestampMillis = timestampMillis,
            confidenceScore = score,
            confidenceLevel = level,
            captureSource = source,
            completeness = completeness,
            status = OfferStatus.ACTIVA,
            rawText = rawText.trim(),
            parserDiagnostics = diagnostics.joinToString(" · ")
        )
    }
}
