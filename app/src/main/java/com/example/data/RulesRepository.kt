package com.example.data

import com.example.data.preferences.SettingsDataStore
import com.example.model.ProfitabilityRules
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

data class RulesValidationResult(
    val isValid: Boolean,
    val errorMessage: String? = null
)

/**
 * Repositorio dedicado a las reglas económicas y operativas del conductor.
 * Encapsula validación estricta antes de persistir en SettingsDataStore.
 */
class RulesRepository(
    private val settingsDataStore: SettingsDataStore
) {
    val rulesFlow: Flow<ProfitabilityRules> = settingsDataStore.settingsFlow.map { it.rules }

    fun validate(rules: ProfitabilityRules): RulesValidationResult {
        return when {
            rules.operatingCostPerKm < 0.0 ->
                RulesValidationResult(false, "El costo operacional por km no puede ser negativo.")
            rules.minGrossFarePerKm <= 0.0 ->
                RulesValidationResult(false, "El ingreso bruto mínimo por km debe ser mayor que 0.")
            rules.minGrossFarePerKm <= rules.operatingCostPerKm ->
                RulesValidationResult(false, "El ingreso bruto mínimo/km debe superar el costo operacional/km.")
            rules.targetNetProfitPerHour <= 0.0 ->
                RulesValidationResult(false, "La ganancia neta objetivo por hora debe ser mayor que 0.")
            rules.minAbsoluteNetProfit < 0.0 ->
                RulesValidationResult(false, "El piso absoluto de ganancia neta no puede ser negativo.")
            rules.maxPickupDistanceKm < 0.2 || rules.maxPickupDistanceKm > 50.0 ->
                RulesValidationResult(false, "La distancia máxima de recogida debe estar entre 0.2 y 50 km.")
            rules.maxPickupTimeMinutes !in 1..60 ->
                RulesValidationResult(false, "El tiempo máximo de recogida debe estar entre 1 y 60 minutos.")
            rules.safetyBufferMinutes !in 0..30 ->
                RulesValidationResult(false, "El tiempo adicional de seguridad debe estar entre 0 y 30 minutos.")
            rules.platformDeductionPercent < 0.0 || rules.platformDeductionPercent > 50.0 ->
                RulesValidationResult(false, "La deducción de plataforma debe estar entre 0% y 50%.")
            rules.minOcrConfidence < 0.20f || rules.minOcrConfidence > 0.95f ->
                RulesValidationResult(false, "La confianza mínima OCR debe estar entre 20% y 95%.")
            rules.maxOfferAgeSeconds !in 10..300 ->
                RulesValidationResult(false, "La antigüedad máxima comparable debe estar entre 10 y 300 segundos.")
            !rules.uberEnabled && !rules.inDriveEnabled ->
                RulesValidationResult(false, "Activa al menos una plataforma (Uber Driver o inDrive).")
            else -> RulesValidationResult(true)
        }
    }

    suspend fun saveRules(rules: ProfitabilityRules): RulesValidationResult {
        val validation = validate(rules)
        if (!validation.isValid) return validation
        settingsDataStore.updateProfitabilityRules(rules)
        return validation
    }

    suspend fun resetDefaults() {
        settingsDataStore.resetProfitabilityRules()
    }
}
