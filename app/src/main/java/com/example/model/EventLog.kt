package com.example.model

enum class LogLevel(val labelEs: String) {
    INFO("INFO"),
    OFFER("OFERTA"),
    WARN("AVISO"),
    ERROR("ERROR")
}

enum class LogComponent(val labelEs: String) {
    ACCESSIBILITY("Accesibilidad"),
    CAPTURE("Captura"),
    OCR("OCR"),
    PARSER("Parser"),
    PROFITABILITY("Rentabilidad"),
    COMPARISON("Comparador"),
    OVERLAY("Flotante"),
    COMPATIBILITY("HONOR"),
    SYSTEM("Sistema")
}

data class EventLog(
    val id: Long = 0L,
    val timestampMillis: Long,
    val level: LogLevel,
    val component: LogComponent,
    val message: String,
    val details: String? = null
)

/**
 * Reglas económicas y operativas configurables por el conductor (persistidas en DataStore).
 * Valores iniciales calibrados para Chevrolet Tracker 2014 1.8 en COP.
 */
data class ProfitabilityRules(
    val vehicleName: String = "Chevrolet Tracker 2014 1.8",
    val fuelEfficiencyKmPerGallon: Double = 34.0,
    val operatingCostPerKm: Double = 650.0,
    val minGrossFarePerKm: Double = 1500.0,
    val targetNetProfitPerHour: Double = 14000.0,
    /** Piso absoluto de ganancia neta: evita que un bono fijo infle el Rkm en viajes cortos. */
    val minAbsoluteNetProfit: Double = 3500.0,
    val safetyBufferMinutes: Int = 3,
    val maxPickupDistanceKm: Double = 2.5,
    val maxPickupTimeMinutes: Int = 8,
    val platformDeductionPercent: Double = 0.0,
    val minOcrConfidence: Float = 0.45f,
    val overlayPersistentWhileActive: Boolean = true,
    val overlayAutoHideSeconds: Int = 0,
    val maxOfferAgeSeconds: Int = 30,
    val uberEnabled: Boolean = true,
    val inDriveEnabled: Boolean = true,
    val preferredDestinationZones: String = "",
    val avoidedDestinationZones: String = ""
) {
    // Alias de compatibilidad interna
    val minFarePerKm: Double get() = minGrossFarePerKm
    val minFarePerHour: Double get() = targetNetProfitPerHour
    val comparisonWindowSeconds: Int get() = maxOfferAgeSeconds
}

data class ReaderSettings(
    val debounceMillis: Long = 2500L,
    val autoOcrFallbackEnabled: Boolean = true,
    val overlayEnabled: Boolean = true,
    val minConfidenceToPersist: Float = 0.35f,
    val includeRawDumpInLogs: Boolean = false,
    val rules: ProfitabilityRules = ProfitabilityRules()
)

data class ReaderRuntimeState(
    val isReaderActive: Boolean = false,
    val isAccessibilityEnabled: Boolean = false,
    val isAccessibilityConnected: Boolean = false,
    val isMediaProjectionActive: Boolean = false,
    val isOverlayPermissionGranted: Boolean = false,
    val isNotificationPermissionGranted: Boolean = true,
    val isBatteryOptimizationIgnored: Boolean = false,
    val isOverlayVisible: Boolean = false,
    val isOcrProcessing: Boolean = false,
    val lastDetectedPackage: String? = null,
    val lastReadTimestampMillis: Long? = null,
    val lastErrorMessage: String? = null
)
