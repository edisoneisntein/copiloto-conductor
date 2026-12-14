package com.example.parser

import com.example.model.ConfidenceLevel
import com.example.model.OfferCompleteness
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

internal data class MoneyCandidate(
    val amount: Double,
    val currency: String,
    val isBonus: Boolean,
    val isCounterOffer: Boolean,
    val isExplicitOffer: Boolean,
    val lineIndex: Int
)

internal data class DistanceCandidate(
    val km: Double,
    val originalUnit: String,
    val lineIndex: Int,
    val isPickupHint: Boolean,
    val isTripHint: Boolean,
    val hasApproxTilde: Boolean = false
)

internal data class TimeCandidate(
    val minutes: Int,
    val lineIndex: Int,
    val isPickupHint: Boolean,
    val isTripHint: Boolean
)

// Hacemos público para poder usarlo desde InDriveOfferParser cuando extraemos datos del badge del mapa
data class ParsedTimeResult(
    val pickupMinutes: Int?,
    val tripMinutes: Int?,
    val totalMinutes: Int?
)

/**
 * Primitivas compartidas puras de extracción y validación (sin dependencias Android).
 * Soporta formatos colombianos ("COL$8,000", "$14.500", "$18.500 COP", "$1.250.000"),
 * distancias aproximadas ("~2,2 km", "~350 m") e internacionales, sin inventar datos faltantes.
 */
internal object ParsingPrimitives {

    // Incluye explícitamente COL$ (formato observado en inDrive Colombia: "COL$8,000")
    private val PREFIX_MONEY_REGEX = Regex(
        """([+-]?)\s*(COL\$|US\$|MX\$|RD\$|COP\$|S/|COP|USD|MXN|EUR|ARS|CLP|\$|€)\s*([0-9]{1,3}(?:[.,][0-9]{3})*(?:[.,][0-9]{1,2})?|[0-9]+(?:[.,][0-9]{1,2})?)""",
        RegexOption.IGNORE_CASE
    )

    private val SUFFIX_MONEY_REGEX = Regex(
        """([+-]?)\s*([0-9]{1,3}(?:[.,][0-9]{3})*(?:[.,][0-9]{1,2})?|[0-9]+(?:[.,][0-9]{1,2})?)\s*(COL\$|COP|USD|MXN|EUR|ARS|CLP|€)""",
        RegexOption.IGNORE_CASE
    )

    // Acepta prefijo opcional "~" o "≈" y coma/punto decimal ("~2,2 km", "~350 m", "1.4 km")
    private val DISTANCE_REGEX = Regex(
        """(?:^|[\s(•·\-])([~≈])?\s*([0-9]+(?:[.,][0-9]{1,2})?)\s*(kms?|kil[oó]metros?|millas?|miles?|mi|mts?|metros?|m)\b""",
        RegexOption.IGNORE_CASE
    )

    val APPROX_DISTANCE_LINE_REGEX = Regex(
        """^\s*[~≈]\s*[0-9]+(?:[.,][0-9]{1,2})?\s*(?:kms?|kil[oó]metros?|mts?|metros?|m)\b""",
        RegexOption.IGNORE_CASE
    )

    private val HOURS_MINUTES_REGEX = Regex(
        """\b([0-9]{1,2})\s*(?:h|hr|hrs|hora|horas)\s*([0-9]{1,2})\s*(?:m|min|mins|minutos?)\b""",
        RegexOption.IGNORE_CASE
    )

    // Patrón para badge del mapa inDrive: "22 min / 11,5 km" o "15 min / 8,2 km"
    // Este es el dato más fiable para viaje cuando está visible
    internal val TRIP_BADGE_REGEX = Regex(
        """\b(\d{1,3})\s*min\s*/\s*([\d,]+)\s*km\b""",
        RegexOption.IGNORE_CASE
    )

    private val MINUTES_ONLY_REGEX = Regex(
        """\b([0-9]{1,3})\s*(?:min|mins|minutos?)\b""",
        RegexOption.IGNORE_CASE
    )

    private val REQUEST_AGE_SECONDS_REGEX = Regex(
        """^\s*(?:hace\s+)?([0-9]{1,3})\s*(?:seg\.?|segs\.?|segundos?|s)\s*$""",
        RegexOption.IGNORE_CASE
    )

    private val REQUEST_AGE_MINUTES_REGEX = Regex(
        """^\s*(?:hace\s+)?([0-9]{1,2})\s*(?:min\.?|mins\.?|minutos?)\s*$""",
        RegexOption.IGNORE_CASE
    )

    private val PASSENGER_RATING_REGEX = Regex(
        """(?:^|[\s★⭐(])([0-5][.,][0-9]{1,2})(?:[\s★⭐)]|$)"""
    )

    private val ORIGIN_LABEL_REGEX = Regex(
        """^(?:origen|recogida|desde|punto de partida|pickup|recoger en|punto a)\s*[:\-]\s*(.+)$""",
        RegexOption.IGNORE_CASE
    )

    private val DESTINATION_LABEL_REGEX = Regex(
        """^(?:destino|hasta|entrega|dropoff|llevar a|punto de destino|punto b)\s*[:\-]\s*(.+)$""",
        RegexOption.IGNORE_CASE
    )

    private val ONLY_METRIC_LINE_REGEX = Regex(
        """^[~≈0-9.,\s()•·\-+]*?(min\.?|mins\.?|minutos?|seg\.?|segs\.?|segundos?|km|kms|m|mts|mi|h|hr|hrs)[\s0-9.,()•·\-+~≈a-záéíóú]*$"""
    )

    private val RATING_LINE_REGEX = Regex(
        """^[★⭐*\s]*[0-5][.,][0-9]{1,2}[\s★⭐*(\d)\s]*$"""
    )

    private val BONUS_KEYWORDS = listOf(
        "bono", "extra", "tarifa dinámica", "tarifa dinamica", "surge", "propina", "incentivo", "adicional"
    )

    private val EXPLICIT_OFFER_KEYWORDS = listOf(
        "aceptar por", "pasajero ofrece", "tarifa ofrecida", "oferta del pasajero", "precio ofrecido"
    )

    private val COUNTER_OFFER_HEADER_KEYWORDS = listOf(
        "ofrece tu tarifa", "ofrecer tu tarifa", "contraoferta", "sugerir precio", "tu oferta"
    )

    private val COUNTER_OFFER_LINE_KEYWORDS = listOf(
        "ofrecer ", "contraoferta", "subir a "
    )

    // Sin "a " genérico: evita falsos positivos en frases como "Viaje a Aeropuerto"
    private val PICKUP_KEYWORDS = listOf(
        "recog", "pasajer", "punto de partida", "hasta el punto", "pickup", "away",
        "de distancia", "de ti", "hasta ti", "para recoger", "hasta el pasajero", "cerca de ti"
    )

    // Patrón preciso para prefijos como "A 800 m..." o "~2,2 km"
    private val PICKUP_DISTANCE_PREFIX_REGEX = Regex("""^\s*(?:a\s+|[~≈]\s*)[0-9]""", RegexOption.IGNORE_CASE)

    private val TRIP_KEYWORDS = listOf(
        "viaje", "recorrid", "trayect", "destino", "dropoff", "trip", "carrera", "ruta"
    )

    private val ADDRESS_KEYWORDS = listOf(
        "calle", "cl", "cra", "kr", "carrera", "av", "avenida", "blvd", "bulevar",
        "paseo", "plaza", "aeropuerto", "terminal", "estaci[oó]n", "centro",
        "barrio", "sector", "urb", "urbanizaci[oó]n", "autopista", "diagonal",
        "transversal", "calzada", "colonia", "zona", "hospital", "parque",
        "mall", "c\\.c\\.", "st", "street", "ave", "rd", "road", "dr", "dg", "tv", "ak", "ac"
    )

    private val UI_NOISE_EXACT = setOf(
        "aceptar", "rechazar", "accept", "decline", "uberx", "uber comfort",
        "uber flash", "uber moto", "uber black", "uber priority", "efectivo",
        "tarjeta", "exclusivo", "radar de viajes", "trip radar", "nuevo viaje",
        "nueva solicitud", "verificado", "indrive", "indriver", "ofrecer tu tarifa",
        "ofrece tu tarifa", "cerrar", "omitir", "ignorar", "precio justo", "solicitudes"
    )

    private val UI_NOISE_PREFIX = listOf(
        "aceptar", "rechazar", "incluye", "tarifa", "exclusivo", "calificaci",
        "estrellas", "ofrece tu", "ofrecer tu", "pago en", "efectivo", "transferencia",
        "precio justo"
    )

    fun normalizeLines(rawText: String): List<String> {
        return rawText
            .replace('\u00A0', ' ')
            .lines()
            .map { it.replace(Regex("\\s+"), " ").trim() }
            .filter { it.isNotBlank() }
    }

    /**
     * Corrige artefactos frecuentes de ML Kit OCR en tokens numéricos (ej. "$ 14.5OO" -> "$ 14.500")
     * únicamente junto a símbolos monetarios o dígitos ya presentes.
     */
    fun sanitizeOcrNumericNoise(line: String): String {
        return line
            .replace(Regex("""(COL\$|\$|COP|USD|EUR|€)\s*([0-9.,]*)[oO]([0-9.,oO]*)""")) { m ->
                val tail = (m.groupValues[2] + "0" + m.groupValues[3]).replace('o', '0').replace('O', '0')
                "${m.groupValues[1]} $tail"
            }
            .replace(Regex("""([0-9])[oO]([0-9])""")) { m ->
                "${m.groupValues[1]}0${m.groupValues[2]}"
            }
    }

    fun extractMoneyCandidates(lines: List<String>): List<MoneyCandidate> {
        val results = mutableListOf<MoneyCandidate>()
        var inCounterOfferSection = false

        lines.forEachIndexed { idx, rawLine ->
            val line = sanitizeOcrNumericNoise(rawLine)
            val lower = line.lowercase(Locale.ROOT)
            if (COUNTER_OFFER_HEADER_KEYWORDS.any { lower.contains(it) }) {
                inCounterOfferSection = true
            }

            val prefixMatches = PREFIX_MONEY_REGEX.findAll(line).toList()
            val suffixMatches = SUFFIX_MONEY_REGEX.findAll(line).toList()
            val totalMatchesOnLine = prefixMatches.size + suffixMatches.size

            val lineLooksLikeCounterOffer = inCounterOfferSection ||
                COUNTER_OFFER_LINE_KEYWORDS.any { lower.contains(it) } ||
                totalMatchesOnLine >= 2

            val lineLooksExplicitOffer = EXPLICIT_OFFER_KEYWORDS.any { lower.contains(it) }

            prefixMatches.forEach { match ->
                val sign = match.groupValues[1]
                val rawCurrency = match.groupValues[2].trim()
                val rawNumber = match.groupValues[3].trim()
                val parsed = parseMoneyNumber(rawNumber)
                if (parsed != null && parsed > 0.0 && sign != "-") {
                    val isBonus = sign == "+" || BONUS_KEYWORDS.any { lower.contains(it) }
                    results += MoneyCandidate(
                        amount = parsed,
                        currency = normalizeCurrency(rawCurrency),
                        isBonus = isBonus,
                        isCounterOffer = lineLooksLikeCounterOffer && !lineLooksExplicitOffer,
                        isExplicitOffer = lineLooksExplicitOffer,
                        lineIndex = idx
                    )
                }
            }

            suffixMatches.forEach { match ->
                val sign = match.groupValues[1]
                val rawNumber = match.groupValues[2].trim()
                val rawCurrency = match.groupValues[3].trim()
                val parsed = parseMoneyNumber(rawNumber)
                if (parsed != null && parsed > 0.0 && sign != "-") {
                    val isBonus = sign == "+" || BONUS_KEYWORDS.any { lower.contains(it) }
                    val duplicateOnLine = results.any {
                        it.lineIndex == idx && abs(it.amount - parsed) < 0.001
                    }
                    if (!duplicateOnLine) {
                        results += MoneyCandidate(
                            amount = parsed,
                            currency = normalizeCurrency(rawCurrency),
                            isBonus = isBonus,
                            isCounterOffer = lineLooksLikeCounterOffer && !lineLooksExplicitOffer,
                            isExplicitOffer = lineLooksExplicitOffer,
                            lineIndex = idx
                        )
                    }
                }
            }
        }
        return results
    }

    fun extractDistanceCandidates(lines: List<String>): List<DistanceCandidate> {
        val candidates = mutableListOf<DistanceCandidate>()
        lines.forEachIndexed { idx, rawLine ->
            val line = sanitizeOcrNumericNoise(rawLine)
            val lower = line.lowercase(Locale.ROOT)
            val isPickup = PICKUP_KEYWORDS.any { lower.contains(it) } ||
                PICKUP_DISTANCE_PREFIX_REGEX.containsMatchIn(line)
            val isTrip = TRIP_KEYWORDS.any { lower.contains(it) }

            DISTANCE_REGEX.findAll(line).forEach { match ->
                val tilde = match.groupValues[1].isNotBlank()
                val numStr = match.groupValues[2]
                val unit = match.groupValues[3].lowercase(Locale.ROOT)
                val value = numStr.replace(",", ".").toDoubleOrNull() ?: return@forEach
                if (value <= 0.0) return@forEach

                val km = when {
                    unit.startsWith("km") || unit.startsWith("kil") -> value
                    unit.startsWith("mi") && !unit.startsWith("min") -> value * 1.60934
                    unit == "m" || unit == "mt" || unit == "mts" || unit.startsWith("metro") -> value / 1000.0
                    else -> return@forEach
                }

                if (km in 0.02..500.0) {
                    candidates += DistanceCandidate(
                        km = round2(km),
                        originalUnit = unit,
                        lineIndex = idx,
                        isPickupHint = isPickup || tilde,
                        isTripHint = isTrip,
                        hasApproxTilde = tilde
                    )
                }
            }
        }
        return candidates
    }

    fun classifyDistances(
        candidates: List<DistanceCandidate>,
        diagnostics: MutableList<String>
    ): Pair<Double?, Double?> {
        if (candidates.isEmpty()) {
            diagnostics += "Distancias no detectadas"
            return null to null
        }

        if (candidates.size == 1) {
            val single = candidates.first()
            return when {
                single.isPickupHint && !single.isTripHint -> {
                    diagnostics += "Solo distancia recogida (${single.km} km)"
                    single.km to null
                }
                single.isTripHint && !single.isPickupHint -> {
                    diagnostics += "Solo distancia viaje (${single.km} km)"
                    null to single.km
                }
                else -> {
                    diagnostics += "Distancia única asignada a viaje (${single.km} km); recogida sin dato"
                    null to single.km
                }
            }
        }

        val explicitPickup = candidates.firstOrNull { it.isPickupHint && !it.isTripHint }
        val explicitTrip = candidates.firstOrNull { it.isTripHint && !it.isPickupHint }

        val pickup = explicitPickup?.km ?: candidates[0].km
        val trip = explicitTrip?.km ?: candidates.firstOrNull { it != (explicitPickup ?: candidates[0]) }?.km

        diagnostics += "Recogida: $pickup km · Viaje: $trip km"
        return pickup to trip
    }

    fun extractTimeCandidates(lines: List<String>): List<TimeCandidate> {
        val results = mutableListOf<TimeCandidate>()
        lines.forEachIndexed { idx, rawLine ->
            val line = sanitizeOcrNumericNoise(rawLine)
            val lower = line.lowercase(Locale.ROOT)
            val isPickup = PICKUP_KEYWORDS.any { lower.contains(it) } ||
                PICKUP_DISTANCE_PREFIX_REGEX.containsMatchIn(line)
            val isTrip = TRIP_KEYWORDS.any { lower.contains(it) }

            val consumedRanges = mutableListOf<IntRange>()
            HOURS_MINUTES_REGEX.findAll(line).forEach { match ->
                val hours = match.groupValues[1].toIntOrNull() ?: 0
                val mins = match.groupValues[2].toIntOrNull() ?: 0
                val total = hours * 60 + mins
                if (total in 1..600) {
                    results += TimeCandidate(total, idx, isPickup, isTrip)
                    consumedRanges += match.range
                }
            }

            MINUTES_ONLY_REGEX.findAll(line).forEach { match ->
                val overlaps = consumedRanges.any { match.range.first <= it.last && match.range.last >= it.first }
                if (!overlaps) {
                    val mins = match.groupValues[1].toIntOrNull()
                    if (mins != null && mins in 1..600) {
                        results += TimeCandidate(mins, idx, isPickup, isTrip)
                    }
                }
            }
        }
        return results
    }

    fun classifyTimes(
        candidates: List<TimeCandidate>,
        diagnostics: MutableList<String>
    ): ParsedTimeResult {
        if (candidates.isEmpty()) {
            diagnostics += "Tiempo no detectado"
            return ParsedTimeResult(null, null, null)
        }

        if (candidates.size == 1) {
            val single = candidates.first()
            return when {
                single.isPickupHint && !single.isTripHint -> {
                    diagnostics += "Solo tiempo recogida: ${single.minutes} min"
                    ParsedTimeResult(single.minutes, null, single.minutes)
                }
                single.isTripHint && !single.isPickupHint -> {
                    diagnostics += "Solo tiempo viaje: ${single.minutes} min"
                    ParsedTimeResult(null, single.minutes, single.minutes)
                }
                else -> {
                    diagnostics += "Tiempo estimado único: ${single.minutes} min"
                    ParsedTimeResult(null, single.minutes, single.minutes)
                }
            }
        }

        val explicitPickup = candidates.firstOrNull { it.isPickupHint && !it.isTripHint }
        val explicitTrip = candidates.firstOrNull { it.isTripHint && !it.isPickupHint }

        val pickupTime = explicitPickup?.minutes ?: candidates[0].minutes
        val tripTime = explicitTrip?.minutes ?: candidates.firstOrNull { it != (explicitPickup ?: candidates[0]) }?.minutes
        val total = if (tripTime != null) pickupTime + tripTime else pickupTime

        diagnostics += "Tiempos: recog. ${pickupTime}m + viaje ${tripTime ?: "N/D"}m = ${total}m"
        return ParsedTimeResult(pickupTime, tripTime, total)
    }

    /**
     * Extrae la antigüedad de publicación de una solicitud en lista de inDrive (ej. "48 seg.", "1 min").
     * No debe confundirse con la duración del viaje.
     */
    fun extractRequestAgeSeconds(lines: List<String>): Int? {
        for (line in lines) {
            REQUEST_AGE_SECONDS_REGEX.find(line)?.let { match ->
                val secs = match.groupValues[1].toIntOrNull()
                if (secs != null && secs in 1..3600) return secs
            }
            REQUEST_AGE_MINUTES_REGEX.find(line)?.let { match ->
                val mins = match.groupValues[1].toIntOrNull()
                if (mins != null && mins in 1..60) return mins * 60
            }
        }
        return null
    }

    /**
     * Extrae la calificación del pasajero (ej. "4.92 ★" o "4,85").
     */
    fun extractPassengerRating(lines: List<String>): Double? {
        for (line in lines) {
            if (DISTANCE_REGEX.containsMatchIn(line) || PREFIX_MONEY_REGEX.containsMatchIn(line)) continue
            PASSENGER_RATING_REGEX.find(line)?.let { match ->
                val value = match.groupValues[1].replace(",", ".").toDoubleOrNull()
                if (value != null && value in 1.0..5.0) return value
            }
        }
        return null
    }

    fun extractOriginAndDestination(lines: List<String>): Pair<String?, String?> {
        var explicitOrigin: String? = null
        var explicitDestination: String? = null

        lines.forEach { line ->
            ORIGIN_LABEL_REGEX.find(line)?.let { match ->
                val value = match.groupValues[1].trim()
                if (value.length >= 3 && explicitOrigin == null) {
                    explicitOrigin = value
                }
            }
            DESTINATION_LABEL_REGEX.find(line)?.let { match ->
                val value = match.groupValues[1].trim()
                if (value.length >= 3 && explicitDestination == null) {
                    explicitDestination = value
                }
            }
        }

        if (explicitOrigin != null && explicitDestination != null) {
            return explicitOrigin to explicitDestination
        }

        val addressCandidates = lines.filter { line ->
            isLikelyAddressLine(line) &&
                line != explicitOrigin &&
                line != explicitDestination
        }

        val finalOrigin = explicitOrigin ?: addressCandidates.getOrNull(0)
        val remaining = addressCandidates.filterNot { it == finalOrigin }
        val finalDestination = explicitDestination ?: remaining.getOrNull(0)

        return finalOrigin to finalDestination
    }

    private fun isLikelyAddressLine(line: String): Boolean {
        val trimmed = line.trim()
        if (trimmed.length < 6 || trimmed.length > 110) return false
        val lower = trimmed.lowercase(Locale.ROOT)

        if (UI_NOISE_EXACT.any { lower == it }) return false
        if (UI_NOISE_PREFIX.any { lower.startsWith(it) }) return false
        if (PREFIX_MONEY_REGEX.containsMatchIn(trimmed) || SUFFIX_MONEY_REGEX.containsMatchIn(trimmed)) return false
        if (ONLY_METRIC_LINE_REGEX.matches(lower)) return false
        if (RATING_LINE_REGEX.matches(lower)) return false

        val hasAddressKeyword = ADDRESS_KEYWORDS.any { kw ->
            Regex("(^|[\\s,.;:(])$kw([\\s,.;:)]|$)").containsMatchIn(lower)
        }
        val hasHouseNumberPattern = trimmed.contains("#") && trimmed.any { it.isDigit() }
        val hasCommaPlacePattern = trimmed.contains(",") &&
            trimmed.count { it.isLetter() } >= 6 &&
            !lower.contains("min") &&
            !lower.contains("km")

        return hasAddressKeyword || hasHouseNumberPattern || hasCommaPlacePattern
    }

    /**
     * Normaliza montos con separadores de miles por punto o coma:
     * - "8,000" o "11,400" (coma seguida de exactamente 3 dígitos) -> 8000.0 / 11400.0
     * - "14.500" / "1.250.000" -> 14500.0 / 1250000.0
     * - "32,40" / "14.50" -> 32.40 / 14.50
     */
    fun parseMoneyNumber(raw: String): Double? {
        val cleaned = raw.replace(" ", "").trim()
        if (cleaned.isEmpty()) return null

        val hasDot = cleaned.contains('.')
        val hasComma = cleaned.contains(',')

        val normalized = when {
            hasDot && hasComma -> {
                val lastDot = cleaned.lastIndexOf('.')
                val lastComma = cleaned.lastIndexOf(',')
                if (lastComma > lastDot) {
                    // Formato colombiano/europeo: 1.250,50
                    cleaned.replace(".", "").replace(",", ".")
                } else {
                    // Formato US/inDrive: 1,250.50
                    cleaned.replace(",", "")
                }
            }
            hasDot -> {
                val parts = cleaned.split('.')
                if (parts.size == 2 && parts[1].length == 3 && parts[0].length >= 1) {
                    // Separador de miles colombiano: 14.500 / 18.000
                    cleaned.replace(".", "")
                } else if (parts.size > 2) {
                    // Miles múltiples: 1.250.000
                    cleaned.replace(".", "")
                } else {
                    cleaned
                }
            }
            hasComma -> {
                val parts = cleaned.split(',')
                if (parts.size == 2 && parts[1].length == 3 && parts[0].length >= 1) {
                    // Separador de miles con coma (ej. COL$8,000 / COL$11,400)
                    cleaned.replace(",", "")
                } else if (parts.size > 2 && parts.drop(1).all { it.length == 3 }) {
                    // Miles múltiples con coma: 1,250,000
                    cleaned.replace(",", "")
                } else if (parts.size == 2 && parts[1].length in 1..2) {
                    // Decimal europeo/latino: 32,40
                    cleaned.replace(",", ".")
                } else {
                    cleaned.replace(",", "")
                }
            }
            else -> cleaned
        }

        return normalized.toDoubleOrNull()
    }

    fun calculateConfidenceAndCompleteness(
        hasFare: Boolean,
        hasPickupDistance: Boolean,
        hasTripDistance: Boolean,
        hasTime: Boolean,
        hasOrigin: Boolean,
        hasDestination: Boolean
    ): Triple<Float, ConfidenceLevel, OfferCompleteness> {
        var score = 0f
        if (hasFare) score += 0.35f
        if (hasTripDistance) score += 0.20f
        if (hasPickupDistance) score += 0.15f
        if (hasTime) score += 0.15f
        if (hasOrigin) score += 0.075f
        if (hasDestination) score += 0.075f

        if (!hasFare) {
            score = score.coerceAtMost(0.30f)
        }
        val rounded = (score * 100f).roundToInt() / 100f
        val level = when {
            rounded >= 0.75f -> ConfidenceLevel.ALTA
            rounded >= 0.45f -> ConfidenceLevel.MEDIA
            else -> ConfidenceLevel.BAJA
        }
        val completeness = when {
            hasFare && hasPickupDistance && hasTripDistance && hasTime -> OfferCompleteness.COMPLETA
            hasFare && (hasPickupDistance || hasTripDistance || hasTime) -> OfferCompleteness.PARCIAL
            else -> OfferCompleteness.INSUFICIENTE
        }
        return Triple(rounded, level, completeness)
    }

    fun normalizeCurrency(raw: String): String {
        val upper = raw.uppercase(Locale.ROOT).trim()
        return when (upper) {
            "COL$" -> "COL$"
            "COP$" -> "COP"
            "$", "US$", "MX$", "RD$", "COP", "USD", "MXN", "EUR", "€", "S/", "ARS", "CLP" -> upper
            else -> raw.trim()
        }
    }

    fun formatDouble(value: Double): String {
        return if (value % 1.0 == 0.0 && value >= 1000.0) {
            String.format(Locale.US, "%.0f", value)
        } else {
            String.format(Locale.US, "%.2f", value)
        }
    }

    fun round2(value: Double): Double = (value * 100.0).roundToInt() / 100.0

    /**
     * Extrae datos del badge del mapa inDrive: "X min / Y km".
     * Este es el dato más fiable para viaje cuando está visible.
     * Debe buscarse PRIMERO antes de cualquier otro parseo de tiempo/distancia.
     */
    fun extractTripBadge(lines: List<String>): Pair<Int?, Double?> {
        for (line in lines) {
            val match = TRIP_BADGE_REGEX.find(line) ?: continue
            val minutes = match.groupValues[1].toIntOrNull()
            val kmStr = match.groupValues[2].replace(",", ".")
            val km = kmStr.toDoubleOrNull()
            if (minutes != null && km != null && minutes > 0 && km > 0) {
                return minutes to km
            }
        }
        return null to null
    }

    /**
     * Filtra tiempos que son claramente antigüedad del pasajero (segundos o minutos recientes).
     * No deben usarse para cálculos de viaje ni recogida.
     */
    fun isPassengerAgeIndicator(text: String): Boolean {
        val lower = text.lowercase(Locale.ROOT)
        // Patrones de antigüedad: "hace 3 min", "1 min", "48 seg", etc.
        val agePatterns = listOf(
            """hace\s+\d+\s*min""",
            """hace\s+\d+\s*seg""",
            """^\d+\s*min$""",  // Línea únicamente "3 min" o "2 min"
            """^\d+\s*seg$"""   // Línea únicamente "48 seg"
        )
        return agePatterns.any { Regex(it, RegexOption.IGNORE_CASE).containsMatchIn(lower) }
    }
}
