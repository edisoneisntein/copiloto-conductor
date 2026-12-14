package com.example.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.model.ProfitabilityRules
import com.example.model.ReaderSettings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.copilotoDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "copiloto_reader_preferences"
)

class SettingsDataStore(private val context: Context) {

    private object Keys {
        val DEBOUNCE_MILLIS = longPreferencesKey("debounce_millis")
        val AUTO_OCR_FALLBACK = booleanPreferencesKey("auto_ocr_fallback")
        val OVERLAY_ENABLED = booleanPreferencesKey("overlay_enabled")
        val MIN_CONFIDENCE_TO_PERSIST = floatPreferencesKey("min_confidence_to_persist")
        val INCLUDE_RAW_DUMP_IN_LOGS = booleanPreferencesKey("include_raw_dump_in_logs")

        // Reglas económicas y operativas v0.2 (Chevrolet Tracker 2014 1.8 COP)
        val VEHICLE_NAME = stringPreferencesKey("rules_v2_vehicle_name")
        val FUEL_EFFICIENCY = doublePreferencesKey("rules_v2_fuel_efficiency")
        val OPERATING_COST_PER_KM = doublePreferencesKey("rules_v2_operating_cost_per_km")
        val MIN_GROSS_FARE_PER_KM = doublePreferencesKey("rules_v2_min_gross_per_km")
        val TARGET_NET_PER_HOUR = doublePreferencesKey("rules_v2_target_net_per_hour")
        val MIN_ABSOLUTE_NET = doublePreferencesKey("rules_v2_min_absolute_net")
        val SAFETY_BUFFER_MINUTES = intPreferencesKey("rules_v2_safety_buffer_min")
        val MAX_PICKUP_DISTANCE_KM = doublePreferencesKey("rules_v2_max_pickup_km")
        val MAX_PICKUP_TIME_MINUTES = intPreferencesKey("rules_v2_max_pickup_min")
        val PLATFORM_DEDUCTION_PCT = doublePreferencesKey("rules_v2_deduction_pct")
        val MIN_OCR_CONFIDENCE = floatPreferencesKey("rules_v2_min_ocr_confidence")
        val OVERLAY_PERSISTENT = booleanPreferencesKey("rules_v2_overlay_persistent")
        val OVERLAY_AUTO_HIDE_SEC = intPreferencesKey("rules_v2_overlay_autohide_sec")
        val MAX_OFFER_AGE_SECONDS = intPreferencesKey("rules_v2_max_offer_age_sec")
        val UBER_ENABLED = booleanPreferencesKey("rules_v2_uber_enabled")
        val INDRIVE_ENABLED = booleanPreferencesKey("rules_v2_indrive_enabled")
        val PREFERRED_ZONES = stringPreferencesKey("rules_v2_preferred_zones")
        val AVOIDED_ZONES = stringPreferencesKey("rules_v2_avoided_zones")
    }

    val settingsFlow: Flow<ReaderSettings> = context.copilotoDataStore.data.map { prefs ->
        val d = ProfitabilityRules()
        ReaderSettings(
            debounceMillis = prefs[Keys.DEBOUNCE_MILLIS] ?: 2500L,
            autoOcrFallbackEnabled = prefs[Keys.AUTO_OCR_FALLBACK] ?: true,
            overlayEnabled = prefs[Keys.OVERLAY_ENABLED] ?: true,
            minConfidenceToPersist = prefs[Keys.MIN_CONFIDENCE_TO_PERSIST] ?: 0.35f,
            includeRawDumpInLogs = prefs[Keys.INCLUDE_RAW_DUMP_IN_LOGS] ?: false,
            rules = ProfitabilityRules(
                vehicleName = prefs[Keys.VEHICLE_NAME] ?: d.vehicleName,
                fuelEfficiencyKmPerGallon = prefs[Keys.FUEL_EFFICIENCY] ?: d.fuelEfficiencyKmPerGallon,
                operatingCostPerKm = prefs[Keys.OPERATING_COST_PER_KM] ?: d.operatingCostPerKm,
                minGrossFarePerKm = prefs[Keys.MIN_GROSS_FARE_PER_KM] ?: d.minGrossFarePerKm,
                targetNetProfitPerHour = prefs[Keys.TARGET_NET_PER_HOUR] ?: d.targetNetProfitPerHour,
                minAbsoluteNetProfit = prefs[Keys.MIN_ABSOLUTE_NET] ?: d.minAbsoluteNetProfit,
                safetyBufferMinutes = prefs[Keys.SAFETY_BUFFER_MINUTES] ?: d.safetyBufferMinutes,
                maxPickupDistanceKm = prefs[Keys.MAX_PICKUP_DISTANCE_KM] ?: d.maxPickupDistanceKm,
                maxPickupTimeMinutes = prefs[Keys.MAX_PICKUP_TIME_MINUTES] ?: d.maxPickupTimeMinutes,
                platformDeductionPercent = prefs[Keys.PLATFORM_DEDUCTION_PCT] ?: d.platformDeductionPercent,
                minOcrConfidence = prefs[Keys.MIN_OCR_CONFIDENCE] ?: d.minOcrConfidence,
                overlayPersistentWhileActive = prefs[Keys.OVERLAY_PERSISTENT] ?: d.overlayPersistentWhileActive,
                overlayAutoHideSeconds = prefs[Keys.OVERLAY_AUTO_HIDE_SEC] ?: d.overlayAutoHideSeconds,
                maxOfferAgeSeconds = prefs[Keys.MAX_OFFER_AGE_SECONDS] ?: d.maxOfferAgeSeconds,
                uberEnabled = prefs[Keys.UBER_ENABLED] ?: d.uberEnabled,
                inDriveEnabled = prefs[Keys.INDRIVE_ENABLED] ?: d.inDriveEnabled,
                preferredDestinationZones = prefs[Keys.PREFERRED_ZONES] ?: d.preferredDestinationZones,
                avoidedDestinationZones = prefs[Keys.AVOIDED_ZONES] ?: d.avoidedDestinationZones
            )
        )
    }

    suspend fun setDebounceMillis(millis: Long) {
        context.copilotoDataStore.edit { it[Keys.DEBOUNCE_MILLIS] = millis.coerceIn(1000L, 15000L) }
    }

    suspend fun setAutoOcrFallbackEnabled(enabled: Boolean) {
        context.copilotoDataStore.edit { it[Keys.AUTO_OCR_FALLBACK] = enabled }
    }

    suspend fun setOverlayEnabled(enabled: Boolean) {
        context.copilotoDataStore.edit { it[Keys.OVERLAY_ENABLED] = enabled }
    }

    suspend fun setIncludeRawDumpInLogs(enabled: Boolean) {
        context.copilotoDataStore.edit { it[Keys.INCLUDE_RAW_DUMP_IN_LOGS] = enabled }
    }

    suspend fun updateProfitabilityRules(rules: ProfitabilityRules) {
        context.copilotoDataStore.edit { prefs ->
            prefs[Keys.VEHICLE_NAME] = rules.vehicleName.ifBlank { "Chevrolet Tracker 2014 1.8" }
            prefs[Keys.FUEL_EFFICIENCY] = rules.fuelEfficiencyKmPerGallon.coerceIn(5.0, 200.0)
            prefs[Keys.OPERATING_COST_PER_KM] = rules.operatingCostPerKm.coerceAtLeast(0.0)
            prefs[Keys.MIN_GROSS_FARE_PER_KM] = rules.minGrossFarePerKm.coerceAtLeast(0.0)
            prefs[Keys.TARGET_NET_PER_HOUR] = rules.targetNetProfitPerHour.coerceAtLeast(0.0)
            prefs[Keys.MIN_ABSOLUTE_NET] = rules.minAbsoluteNetProfit.coerceAtLeast(0.0)
            prefs[Keys.SAFETY_BUFFER_MINUTES] = rules.safetyBufferMinutes.coerceIn(0, 30)
            prefs[Keys.MAX_PICKUP_DISTANCE_KM] = rules.maxPickupDistanceKm.coerceIn(0.2, 50.0)
            prefs[Keys.MAX_PICKUP_TIME_MINUTES] = rules.maxPickupTimeMinutes.coerceIn(1, 60)
            prefs[Keys.PLATFORM_DEDUCTION_PCT] = rules.platformDeductionPercent.coerceIn(0.0, 50.0)
            prefs[Keys.MIN_OCR_CONFIDENCE] = rules.minOcrConfidence.coerceIn(0.20f, 0.95f)
            prefs[Keys.OVERLAY_PERSISTENT] = rules.overlayPersistentWhileActive
            prefs[Keys.OVERLAY_AUTO_HIDE_SEC] = rules.overlayAutoHideSeconds.coerceIn(0, 60)
            prefs[Keys.MAX_OFFER_AGE_SECONDS] = rules.maxOfferAgeSeconds.coerceIn(10, 300)
            prefs[Keys.UBER_ENABLED] = rules.uberEnabled
            prefs[Keys.INDRIVE_ENABLED] = rules.inDriveEnabled
            prefs[Keys.PREFERRED_ZONES] = rules.preferredDestinationZones.trim()
            prefs[Keys.AVOIDED_ZONES] = rules.avoidedDestinationZones.trim()
        }
    }

    suspend fun resetProfitabilityRules() {
        updateProfitabilityRules(ProfitabilityRules())
    }
}
