package com.example.model

import java.util.Locale

enum class RidePlatform(val shortLabel: String, val displayName: String) {
    UBER("UBER", "Uber Driver"),
    INDRIVE("INDRIVE", "inDrive"),
    UNKNOWN("OTRA", "No identificada")
}

enum class CaptureSource(val labelEs: String) {
    ACCESSIBILITY("Accesibilidad"),
    OCR("OCR · ML Kit"),
    MANUAL_TEST("Modo Prueba")
}

enum class ConfidenceLevel(val labelEs: String) {
    ALTA("Alta"),
    MEDIA("Media"),
    BAJA("Baja")
}

enum class OfferCompleteness(val labelEs: String) {
    COMPLETA("Completa"),
    PARCIAL("Parcial"),
    INSUFICIENTE("Insuficiente")
}

enum class OfferStatus(val labelEs: String) {
    ACTIVA("Activa"),
    ACTUALIZADA("Actualizada"),
    VENCIDA("Vencida")
}

/** Alias normalizado de dominio para el contrato Offer v0.2 */
typealias Offer = OfferData

/**
 * Estructura normalizada común de una oferta (Uber Driver o inDrive).
 * Regla estricta: ningún valor faltante se inventa; permanece en null.
 */
data class OfferData(
    val id: Long = 0L,
    val platform: String,
    val offeredFare: Double?,
    val currencySymbol: String?,
    val pickupDistanceKm: Double?,
    val tripDistanceKm: Double?,
    val pickupTimeMinutes: Int? = null,
    val tripTimeMinutes: Int? = null,
    val estimatedMinutes: Int?,
    val origin: String?,
    val destination: String?,
    val timestampMillis: Long,
    val confidenceScore: Float,
    val confidenceLevel: ConfidenceLevel,
    val captureSource: CaptureSource,
    val completeness: OfferCompleteness = OfferCompleteness.PARCIAL,
    val status: OfferStatus = OfferStatus.ACTIVA,
    val rawText: String,
    val parserDiagnostics: String = "",
    val isListPreview: Boolean = false,
    val passengerRating: Double? = null,
    val requestAgeSeconds: Int? = null,
    val isFairPriceTag: Boolean = false
) {
    // Propiedades normalizadas según contrato Offer v0.2
    val fare: Double? get() = offeredFare
    val detectedAt: Long get() = timestampMillis
    val confidence: Float get() = confidenceScore
    val source: CaptureSource get() = captureSource

    val totalTimeMinutes: Int?
        get() = when {
            pickupTimeMinutes != null && tripTimeMinutes != null -> pickupTimeMinutes + tripTimeMinutes
            estimatedMinutes != null -> estimatedMinutes
            tripTimeMinutes != null -> tripTimeMinutes
            pickupTimeMinutes != null -> pickupTimeMinutes
            else -> null
        }

    val ridePlatform: RidePlatform
        get() {
            val lower = platform.lowercase(Locale.ROOT)
            return when {
                lower.contains("uber") -> RidePlatform.UBER
                lower.contains("indrive") || lower.contains("indriver") -> RidePlatform.INDRIVE
                else -> RidePlatform.UNKNOWN
            }
        }

    /**
     * Distancia total computable únicamente a partir de valores reales detectados (recogida + viaje).
     */
    val totalDistanceKm: Double?
        get() = when {
            pickupDistanceKm != null && tripDistanceKm != null -> pickupDistanceKm + tripDistanceKm
            tripDistanceKm != null -> tripDistanceKm
            pickupDistanceKm != null -> pickupDistanceKm
            else -> null
        }

    val hasCompleteDistancePair: Boolean
        get() = pickupDistanceKm != null && tripDistanceKm != null

    val isDistancePartial: Boolean
        get() = (pickupDistanceKm == null) xor (tripDistanceKm == null)

    val farePerKm: Double?
        get() {
            val f = offeredFare ?: return null
            val d = totalDistanceKm ?: return null
            if (f <= 0.0 || d <= 0.0) return null
            return f / d
        }

    val estimatedHourlyRate: Double?
        get() {
            val f = offeredFare ?: return null
            val mins = totalTimeMinutes ?: return null
            if (f <= 0.0 || mins <= 0) return null
            return f / (mins / 60.0)
        }

    fun isExpiredAt(nowMillis: Long, maxAgeSeconds: Int): Boolean {
        if (status == OfferStatus.VENCIDA) return true
        return (nowMillis - timestampMillis) > (maxAgeSeconds * 1000L)
    }

    /**
     * @param includeListPreviews false excluye las filas de lista de inDrive del comparador:
     * son datos parciales y no deben desplazar a una solicitud abierta con datos completos.
     */
    fun hasMinimumOfferSignal(includeListPreviews: Boolean = true): Boolean {
        if (isListPreview && !includeListPreviews) return false
        val hasFare = offeredFare != null && offeredFare > 0.0
        val hasMetric = pickupDistanceKm != null || tripDistanceKm != null || totalTimeMinutes != null
        return hasFare && (hasMetric || isListPreview)
    }
}
