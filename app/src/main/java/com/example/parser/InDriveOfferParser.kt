package com.example.parser

import com.example.model.CaptureSource
import com.example.model.OfferData
import com.example.model.OfferStatus

/**
 * Parser dedicado exclusivamente a ofertas de inDrive (paquete de referencia: sinet.startup.inDriver).
 * Filtra botones de contraoferta rápida ("Ofrece tu tarifa: $14.000 $15.000 $16.000")
 * y prioriza la oferta real del pasajero ("Aceptar por...", "Pasajero ofrece...").
 * Nunca inventa datos faltantes.
 */
class InDriveOfferParser {

    fun parse(
        rawText: String,
        source: CaptureSource,
        timestampMillis: Long = System.currentTimeMillis()
    ): OfferData {
        val lines = ParsingPrimitives.normalizeLines(rawText)
        val diagnostics = mutableListOf<String>()

        val moneyCandidates = ParsingPrimitives.extractMoneyCandidates(lines)
        val explicitOffer = moneyCandidates.firstOrNull { it.isExplicitOffer && !it.isBonus }
        val cleanPrimary = moneyCandidates.firstOrNull { !it.isBonus && !it.isCounterOffer }
        val fallback = moneyCandidates.firstOrNull { !it.isBonus } ?: moneyCandidates.firstOrNull()
        val selectedFare = explicitOffer ?: cleanPrimary ?: fallback

        if (selectedFare != null) {
            diagnostics += "Tarifa inDrive: ${selectedFare.currency}${ParsingPrimitives.formatDouble(selectedFare.amount)}"
            val counterCount = moneyCandidates.count { it.isCounterOffer }
            if (counterCount > 0) {
                diagnostics += "Contraofertas filtradas: $counterCount"
            }
        } else {
            diagnostics += "Tarifa no detectada"
        }

        // Paso 1: BUSCAR EL BADGE DEL MAPA primero (formato: "22 min / 11,5 km")
        // Este es el dato más fiable para viaje cuando está visible
        val (badgeTripMinutes, badgeTripKm) = ParsingPrimitives.extractTripBadge(lines)
        if (badgeTripMinutes != null && badgeTripKm != null) {
            diagnostics += "Badge mapa: ${badgeTripMinutes} min / ${badgeTripKm} km (viaje)"
        }

        // Paso 2: Extraer distancias de la tarjeta (recogida) y el resto
        val distances = ParsingPrimitives.extractDistanceCandidates(lines)
        val (pickupKm, tripKm) = if (badgeTripKm != null) {
            // Ya tenemos distancia de viaje del badge, solo buscar recogida
            val pickupOnly = distances.filter { it.km in 0.02..500.0 && it.hasApproxTilde }
            val pickup = pickupOnly.firstOrNull()?.km
            if (pickup != null) {
                diagnostics += "Recogida: $pickup km"
            }
            pickup to badgeTripKm
        } else {
            ParsingPrimitives.classifyDistances(distances, diagnostics)
        }

        // Paso 3: Extraer tiempos, pero FILTRAR los que son antigüedad del pasajero
        val times = ParsingPrimitives.extractTimeCandidates(lines)
        val filteredTimes = times.filter { candidate ->
            val line = lines.getOrNull(candidate.lineIndex) ?: ""
            !ParsingPrimitives.isPassengerAgeIndicator(line)
        }

        val parsedTimes = if (badgeTripMinutes != null) {
            // Tenemos el badge del mapa: es el dato principal para tiempo de viaje
            val badgeLineIdx = lines.indexOfFirst { 
                ParsingPrimitives.TRIP_BADGE_REGEX.containsMatchIn(it) 
            }
            
            // El badge del mapa nos da: 22 min / 11,5 km = VIAJE
            // La recogida es ~2,2 km, pero NO hay tiempo explícito de recogida
            // Solo usamos el badge del mapa, ignoramos cualquier otro tiempo extraído
            // (el diagnostic ya se agregó en el paso 1)
            ParsedTimeResult(null, badgeTripMinutes, badgeTripMinutes)
        } else {
            // Sin badge del mapa, clasificamos los tiempos extraídos
            val filteredTimes = times.filter { candidate ->
                val line = lines.getOrNull(candidate.lineIndex) ?: ""
                !ParsingPrimitives.isPassengerAgeIndicator(line)
            }
            ParsingPrimitives.classifyTimes(filteredTimes, diagnostics)
        }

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
            platform = OfferParser.PLATFORM_INDRIVE,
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
