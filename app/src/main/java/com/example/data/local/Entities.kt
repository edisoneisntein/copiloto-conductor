package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.example.model.CaptureSource
import com.example.model.ConfidenceLevel
import com.example.model.EventLog
import com.example.model.LogComponent
import com.example.model.LogLevel
import com.example.model.OfferCompleteness
import com.example.model.OfferData
import com.example.model.OfferStatus

@Entity(tableName = "offers")
data class OfferEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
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
    val confidenceLevel: String,
    val captureSource: String,
    val completeness: String = OfferCompleteness.PARCIAL.name,
    val status: String = OfferStatus.ACTIVA.name,
    val rawText: String,
    val parserDiagnostics: String
) {
    fun toDomain(): OfferData = OfferData(
        id = id,
        platform = platform,
        offeredFare = offeredFare,
        currencySymbol = currencySymbol,
        pickupDistanceKm = pickupDistanceKm,
        tripDistanceKm = tripDistanceKm,
        pickupTimeMinutes = pickupTimeMinutes,
        tripTimeMinutes = tripTimeMinutes,
        estimatedMinutes = estimatedMinutes,
        origin = origin,
        destination = destination,
        timestampMillis = timestampMillis,
        confidenceScore = confidenceScore,
        confidenceLevel = runCatching { ConfidenceLevel.valueOf(confidenceLevel) }
            .getOrDefault(ConfidenceLevel.BAJA),
        captureSource = runCatching { CaptureSource.valueOf(captureSource) }
            .getOrDefault(CaptureSource.ACCESSIBILITY),
        completeness = runCatching { OfferCompleteness.valueOf(completeness) }
            .getOrDefault(OfferCompleteness.PARCIAL),
        status = runCatching { OfferStatus.valueOf(status) }
            .getOrDefault(OfferStatus.ACTIVA),
        rawText = rawText,
        parserDiagnostics = parserDiagnostics
    )

    companion object {
        fun fromDomain(offer: OfferData): OfferEntity = OfferEntity(
            id = offer.id,
            platform = offer.platform,
            offeredFare = offer.offeredFare,
            currencySymbol = offer.currencySymbol,
            pickupDistanceKm = offer.pickupDistanceKm,
            tripDistanceKm = offer.tripDistanceKm,
            pickupTimeMinutes = offer.pickupTimeMinutes,
            tripTimeMinutes = offer.tripTimeMinutes,
            estimatedMinutes = offer.totalTimeMinutes,
            origin = offer.origin,
            destination = offer.destination,
            timestampMillis = offer.timestampMillis,
            confidenceScore = offer.confidenceScore,
            confidenceLevel = offer.confidenceLevel.name,
            captureSource = offer.captureSource.name,
            completeness = offer.completeness.name,
            status = offer.status.name,
            rawText = offer.rawText,
            parserDiagnostics = offer.parserDiagnostics
        )
    }
}

@Entity(tableName = "event_logs")
data class EventLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val timestampMillis: Long,
    val level: String,
    val component: String,
    val message: String,
    val details: String?
) {
    fun toDomain(): EventLog = EventLog(
        id = id,
        timestampMillis = timestampMillis,
        level = runCatching { LogLevel.valueOf(level) }.getOrDefault(LogLevel.INFO),
        component = runCatching { LogComponent.valueOf(component) }.getOrDefault(LogComponent.SYSTEM),
        message = message,
        details = details
    )

    companion object {
        fun fromDomain(log: EventLog): EventLogEntity = EventLogEntity(
            id = log.id,
            timestampMillis = log.timestampMillis,
            level = log.level.name,
            component = log.component.name,
            message = log.message,
            details = log.details
        )
    }
}
