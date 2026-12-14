package com.example.profitability

import com.example.model.CaptureSource
import com.example.model.OfferData
import com.example.model.ProfitabilityRules
import java.util.Locale
import kotlin.math.abs

enum class ProfitabilityVerdict(val labelEs: String) {
    RENTABLE("RENTABLE"),
    REGULAR("REGULAR"),
    NO_RENTABLE("NO RENTABLE"),
    DATOS_INSUFICIENTES("DATOS INSUFICIENTES")
}

enum class DestinationConvenience(val labelEs: String) {
    FAVORABLE("Zona preferida (alta rotación)"),
    DESFAVORABLE("Zona evitada (baja rotación)"),
    NEUTRA("Sin restricción de zona")
}

data class ProfitabilityEvaluation(
    val offer: OfferData,
    val verdict: ProfitabilityVerdict,
    val totalDistanceKm: Double?,
    val effectiveTimeMinutes: Int?,
    val effectiveDriverFare: Double?,
    val deductionAmount: Double?,
    val estimatedOperatingCost: Double?,
    val netProfit: Double?,
    val grossFarePerKm: Double?,
    val effectiveFarePerKm: Double? = null,
    val netProfitPerKm: Double?,
    val projectedNetHourlyRate: Double?,
    val netMarginPercent: Double?,
    val netProfitPerMinute: Double?,
    val passedMinGrossPerKm: Boolean?,
    val passedTargetNetPerHour: Boolean?,
    val passedStrictPickup: Boolean?,
    val destinationConvenience: DestinationConvenience,
    val reasons: List<String>,
    val evaluationTimeMicros: Long,
    val isParseError: Boolean = false,
    val grossFarePerPickupKm: Double? = null,
    /** Estimación honrada en modo lista: (tarifa efectiva - costo de recogida) / km de recogida. Nunca es Rkm real. */
    val estimatedNetPerPickupKm: Double? = null,
    /** Dato duro: distancia máxima que la tarifa efectiva puede cubrir al mínimo por km configurado. */
    val maxProfitablePickupKm: Double? = null
) {
    // Alias de compatibilidad para UI y tests
    val realFarePerKm: Double? get() = grossFarePerKm
    val netFarePerKm: Double? get() = netProfitPerKm
    val projectedHourlyRate: Double? get() = projectedNetHourlyRate
    val passedMinPerKm: Boolean? get() = passedMinGrossPerKm
    val passedMinPerHour: Boolean? get() = passedTargetNetPerHour
    val passedMaxPickup: Boolean? get() = passedStrictPickup
}

/**
 * Motor económico local de rentabilidad (< 3 segundos; ejecución típica < 1 ms).
 *
 * Fórmulas obligatorias:
 * - D = distancia de recogida + distancia del viaje
 * - C = D × costo operacional por km
 * - Tarifa efectiva = tarifa ofrecida × (1 - deducción/100) [sin doble descuento]
 * - G = tarifa efectiva - C
 * - Rkm = G / D
 * - Tiempo efectivo = tiempo total en minutos + tiempo adicional de seguridad (3 min por defecto)
 * - Rh = G / (tiempo efectivo / 60)
 * - M = (G / tarifa ofrecida) × 100
 *
 * Reglas de coherencia y honestidad:
 * - Nunca clasifica como RENTABLE una oferta sin distancia de viaje (como las filas de la lista inDrive).
 * - Descarta lecturas incoherentes (distancia total < 0,3 km, Rkm > 20.000/km o Rh > 250.000/h)
 *   marcando isParseError = true para registrar el error en lugar de mostrar métricas absurdas.
 * - El mínimo por km se compara contra la tarifa EFECTIVA (ya descontada la comisión), no la bruta.
 * - En modo lista se usa el mismo techo de 20.000/km y una métrica estimada claramente etiquetada.
 */
class ProfitabilityCalculator {

    fun evaluate(
        offer: OfferData,
        rules: ProfitabilityRules
    ): ProfitabilityEvaluation {
        val startNanos = System.nanoTime()
        val currency = offer.currencySymbol ?: "$"
        val reasons = mutableListOf<String>()

        val fare = offer.offeredFare?.takeIf { it > 0.0 && it.isFinite() }
        val pickupKm = offer.pickupDistanceKm?.takeIf { it > 0.0 && it.isFinite() }
        val tripKm = if (offer.isListPreview) null else offer.tripDistanceKm?.takeIf { it > 0.0 && it.isFinite() }
        val rawTotalMinutes = if (offer.isListPreview) null else offer.totalTimeMinutes?.takeIf { it > 0 }
        val pickupMinutes = if (offer.isListPreview) null else offer.pickupTimeMinutes?.takeIf { it > 0 }

        // D = distancia de recogida + distancia del viaje (ambas requeridas para cálculo riguroso)
        val totalKm: Double? = if (pickupKm != null && tripKm != null) {
            pickupKm + tripKm
        } else {
            null
        }

        val effectiveTimeMinutes: Int? = if (rawTotalMinutes != null) {
            (rawTotalMinutes + rules.safetyBufferMinutes.coerceAtLeast(0)).takeIf { it > 0 }
        } else {
            null
        }

        val destinationConvenience = evaluateDestination(offer.destination, rules)
        val passedPickupDist = pickupKm?.let { it <= rules.maxPickupDistanceKm }
        val passedPickupTime = pickupMinutes?.let { it <= rules.maxPickupTimeMinutes }
        val passedStrictPickup: Boolean? = when {
            passedPickupDist == null && passedPickupTime == null -> null
            passedPickupDist == false || passedPickupTime == false -> false
            else -> true
        }

        // Métrica honesta parcial en modo lista: bruto por km de recogida, nunca presentada como Rkm total.
        // Usa el MISMO techo de coherencia (20.000/km) que una oferta completa para no rankingear lecturas absurdas.
        val grossPerPickupKm = if (fare != null && pickupKm != null && pickupKm >= MIN_COHERENT_TOTAL_DISTANCE_KM) {
            (fare / pickupKm).takeIf { it.isFinite() && it <= MAX_COHERENT_FARE_PER_KM }
        } else {
            null
        }

        // Validación de coherencia para distancia total imposible (< 0,3 km)
        if (totalKm != null && totalKm < MIN_COHERENT_TOTAL_DISTANCE_KM) {
            val elapsedMicros = ((System.nanoTime() - startNanos) / 1_000L).coerceAtLeast(1L)
            reasons += "Error de parseo: distancia total calculada (${String.format(Locale.US, "%.2f", totalKm)} km) menor al mínimo coherente (${MIN_COHERENT_TOTAL_DISTANCE_KM} km)"
            return buildRejectedParseErrorEvaluation(
                offer = offer,
                destinationConvenience = destinationConvenience,
                reasons = reasons,
                elapsedMicros = elapsedMicros
            )
        }

        val safeDeductionPct = rules.platformDeductionPercent.coerceIn(0.0, 50.0)
        val deductionAmount = if (fare != null && safeDeductionPct > 0.0) {
            fare * (safeDeductionPct / 100.0)
        } else if (fare != null) {
            0.0
        } else {
            null
        }
        val effectiveFare = if (fare != null && deductionAmount != null) {
            fare - deductionAmount
        } else {
            null
        }

        // Dato duro para la lista de inDrive: con esta tarifa, ¿hasta dónde llega el mínimo por km?
        val maxProfitablePickupKm = if (effectiveFare != null && effectiveFare > 0.0 &&
            rules.minGrossFarePerKm > 0.0
        ) {
            (effectiveFare / rules.minGrossFarePerKm).takeIf { it.isFinite() && it <= 250.0 }
        } else {
            null
        }

        val safeOperatingCostPerKm = rules.operatingCostPerKm.coerceAtLeast(0.0)
        val operatingCost = if (totalKm != null && totalKm > 0.0) {
            totalKm * safeOperatingCostPerKm
        } else {
            null
        }

        // En lista no se conoce el viaje: estimación neta tras deducción y costo de recogida.
        // Es un proxy de ordenación, jamás un Rkm real ni un dato de la app.
        val estimatedNetPerPickupKm = if (effectiveFare != null && pickupKm != null &&
            pickupKm >= MIN_COHERENT_TOTAL_DISTANCE_KM && offer.isListPreview
        ) {
            ((effectiveFare - pickupKm * safeOperatingCostPerKm) / pickupKm)
                .takeIf { it.isFinite() && abs(it) <= MAX_COHERENT_FARE_PER_KM }
        } else {
            null
        }

        val netProfit = if (effectiveFare != null && operatingCost != null) {
            effectiveFare - operatingCost
        } else {
            null
        }

        val grossPerKm = if (fare != null && totalKm != null && totalKm > 0.0) {
            fare / totalKm
        } else {
            null
        }

        // Tarifa efectiva por km: es la que realmente recibe el conductor tras la comisión.
        val effectivePerKm = if (effectiveFare != null && totalKm != null && totalKm > 0.0) {
            effectiveFare / totalKm
        } else {
            null
        }

        val netPerKm = if (netProfit != null && totalKm != null && totalKm > 0.0) {
            netProfit / totalKm
        } else {
            null
        }

        val netPerHour = if (netProfit != null && effectiveTimeMinutes != null && effectiveTimeMinutes > 0) {
            netProfit / (effectiveTimeMinutes / 60.0)
        } else {
            null
        }

        val netMarginPct = if (netProfit != null && fare != null && fare > 0.0) {
            (netProfit / fare) * 100.0
        } else {
            null
        }

        val netPerMinute = if (netProfit != null && effectiveTimeMinutes != null && effectiveTimeMinutes > 0) {
            netProfit / effectiveTimeMinutes.toDouble()
        } else {
            null
        }

        // Validación de coherencia económica: rechazar valores imposibles (ej. Rkm > 20.000/km o Rh > 250.000/h)
        val absurdGrossPerKm = grossPerKm != null && grossPerKm > MAX_COHERENT_FARE_PER_KM
        val absurdNetPerKm = netPerKm != null && abs(netPerKm) > MAX_COHERENT_FARE_PER_KM
        val absurdHourlyRate = netPerHour != null && abs(netPerHour) > MAX_COHERENT_HOURLY_RATE
        if (absurdGrossPerKm || absurdNetPerKm || absurdHourlyRate) {
            val elapsedMicros = ((System.nanoTime() - startNanos) / 1_000L).coerceAtLeast(1L)
            reasons += buildString {
                append("Error de parseo: valores económicos fuera de rango coherente (")
                grossPerKm?.let { append("bruto/km=${fmt(currency, it)} ") }
                netPerKm?.let { append("Rkm=${fmt(currency, it)} ") }
                netPerHour?.let { append("Rh=${fmt(currency, it)}/h") }
                append("). Lectura descartada.")
            }
            return buildRejectedParseErrorEvaluation(
                offer = offer,
                destinationConvenience = destinationConvenience,
                reasons = reasons,
                elapsedMicros = elapsedMicros
            )
        }

        // Validación de confianza OCR mínima
        val lowOcrConfidence = offer.captureSource == CaptureSource.OCR &&
            offer.confidenceScore < rules.minOcrConfidence

        if (offer.isListPreview) {
            reasons += "Lista inDrive: viaje no visible (abre la solicitud para calcular rentabilidad real)"
            if (grossPerPickupKm != null) {
                reasons += "Bruto/km recogida (parcial, estimado): ${fmt(currency, grossPerPickupKm)}/km"
            }
            if (estimatedNetPerPickupKm != null) {
                reasons += "Neto estimado/km recogida (estimado, no Rkm): ${fmt(currency, estimatedNetPerPickupKm)}/km"
            }
            if (maxProfitablePickupKm != null) {
                reasons += "km máx rentables según tarifa: ${String.format(Locale.US, "%.1f", maxProfitablePickupKm)} km"
            }
        }
        if (fare == null) reasons += "Falta tarifa ofrecida válida"
        if (pickupKm == null) reasons += "Falta distancia de recogida"
        if (tripKm == null && !offer.isListPreview) reasons += "Falta distancia del viaje"
        if (rawTotalMinutes == null && !offer.isListPreview) reasons += "Falta tiempo estimado válido"
        if (lowOcrConfidence) {
            reasons += "Confianza OCR (${(offer.confidenceScore * 100).toInt()}%) por debajo del mínimo (${(rules.minOcrConfidence * 100).toInt()}%)"
        }
        if (safeDeductionPct > 0.0 && deductionAmount != null && !offer.isListPreview) {
            reasons += "Deducción aplicada una sola vez (${String.format(Locale.US, "%.1f", safeDeductionPct)}%: -${fmt(currency, deductionAmount)})"
        }

        // El mínimo se evalúa sobre la tarifa efectiva (ya descontada la comisión), no sobre la bruta.
        val passedGrossPerKm = effectivePerKm?.let { it >= rules.minGrossFarePerKm }
        val passedNetPerHour = netPerHour?.let { it >= rules.targetNetProfitPerHour }

        if (grossPerKm != null) {
            reasons += "Bruto/km: ${fmt(currency, grossPerKm)}/km"
        }
        if (effectivePerKm != null) {
            val tag = if (passedGrossPerKm == true) "OK" else "Bajo"
            val commissionNote = if (safeDeductionPct > 0.0) " (tras comisión)" else ""
            reasons += "$tag efectivo/km$commissionNote: ${fmt(currency, effectivePerKm)} (mín ${fmt(currency, rules.minGrossFarePerKm)})"
        }
        if (netPerKm != null) {
            reasons += "Rkm neto: ${fmt(currency, netPerKm)}/km"
        }
        if (netProfit != null && rules.minAbsoluteNetProfit > 0.0 &&
            netProfit < rules.minAbsoluteNetProfit
        ) {
            reasons += "Ganancia neta ${fmt(currency, netProfit)} por debajo del piso absoluto ${fmt(currency, rules.minAbsoluteNetProfit)}"
        }
        if (netPerHour != null) {
            val tag = if (passedNetPerHour == true) "OK" else "Bajo"
            reasons += "$tag neto/h (incl. +${rules.safetyBufferMinutes}m seg.): ${fmt(currency, netPerHour)} (obj ${fmt(currency, rules.targetNetProfitPerHour)})"
        }
        if (netMarginPct != null) {
            reasons += "Margen neto: ${String.format(Locale.US, "%.1f", netMarginPct)}%"
        }
        if (pickupKm != null) {
            val distTag = when (passedPickupDist) {
                true -> "OK"
                false -> "EXCEDE"
                null -> "S/D"
            }
            reasons += "Recogida distancia $distTag: ${String.format(Locale.US, "%.2f", pickupKm)} km (máx ${String.format(Locale.US, "%.1f", rules.maxPickupDistanceKm)} km)"
        }
        if (pickupMinutes != null) {
            val timeTag = when (passedPickupTime) {
                true -> "OK"
                false -> "EXCEDE"
                null -> "S/D"
            }
            reasons += "Recogida tiempo $timeTag: $pickupMinutes min (máx ${rules.maxPickupTimeMinutes} min)"
        }
        if (destinationConvenience != DestinationConvenience.NEUTRA) {
            reasons += "Destino: ${destinationConvenience.labelEs}"
        }

        val verdict = resolveVerdict(
            hasAllCoreData = !offer.isListPreview && fare != null && totalKm != null && effectiveTimeMinutes != null && !lowOcrConfidence,
            netProfit = netProfit,
            farePerKmForRules = effectivePerKm,
            netPerHour = netPerHour,
            pickupKm = pickupKm,
            pickupMinutes = pickupMinutes,
            passedGrossPerKm = passedGrossPerKm,
            passedNetPerHour = passedNetPerHour,
            passedStrictPickup = passedStrictPickup,
            destinationConvenience = destinationConvenience,
            rules = rules
        )

        val elapsedMicros = ((System.nanoTime() - startNanos) / 1_000L).coerceAtLeast(1L)

        return ProfitabilityEvaluation(
            offer = offer,
            verdict = verdict,
            totalDistanceKm = totalKm,
            effectiveTimeMinutes = effectiveTimeMinutes,
            effectiveDriverFare = effectiveFare,
            deductionAmount = deductionAmount,
            estimatedOperatingCost = operatingCost,
            netProfit = netProfit,
            grossFarePerKm = grossPerKm,
            effectiveFarePerKm = effectivePerKm,
            netProfitPerKm = netPerKm,
            projectedNetHourlyRate = netPerHour,
            netMarginPercent = netMarginPct,
            netProfitPerMinute = netPerMinute,
            passedMinGrossPerKm = passedGrossPerKm,
            passedTargetNetPerHour = passedNetPerHour,
            passedStrictPickup = passedStrictPickup,
            destinationConvenience = destinationConvenience,
            reasons = reasons,
            evaluationTimeMicros = elapsedMicros,
            isParseError = false,
            grossFarePerPickupKm = grossPerPickupKm,
            estimatedNetPerPickupKm = estimatedNetPerPickupKm,
            maxProfitablePickupKm = maxProfitablePickupKm
        )
    }

    /**
     * Evalúa cada fila de la lista de inDrive por separado y ordena las mejores candidatas.
     * Criterio: cumplimiento de recogida máxima y, como proxy de ingresos,
     * (tarifa efectiva - costo de recogida) / km de recogida, SIEMPRE etiquetado como estimado.
     * Las filas con valores absurdos se descartan antes de ordenar.
     */
    fun evaluateAndRankInDriveList(
        offers: List<OfferData>,
        rules: ProfitabilityRules
    ): List<ProfitabilityEvaluation> {
        return offers
            .map { evaluate(it, rules) }
            .filterNot { it.isParseError }
            .sortedWith(
                compareByDescending<ProfitabilityEvaluation> { it.passedStrictPickup == true }
                    .thenByDescending { it.offer.pickupDistanceKm != null }
                    .thenByDescending { it.estimatedNetPerPickupKm ?: Double.NEGATIVE_INFINITY }
                    .thenByDescending { it.offer.offeredFare ?: 0.0 }
                    .thenByDescending { it.offer.isFairPriceTag }
                    .thenBy { it.offer.pickupDistanceKm ?: Double.MAX_VALUE }
            )
    }

    private fun buildRejectedParseErrorEvaluation(
        offer: OfferData,
        destinationConvenience: DestinationConvenience,
        reasons: List<String>,
        elapsedMicros: Long
    ): ProfitabilityEvaluation {
        return ProfitabilityEvaluation(
            offer = offer,
            verdict = ProfitabilityVerdict.DATOS_INSUFICIENTES,
            totalDistanceKm = null,
            effectiveTimeMinutes = null,
            effectiveDriverFare = null,
            deductionAmount = null,
            estimatedOperatingCost = null,
            netProfit = null,
            grossFarePerKm = null,
            netProfitPerKm = null,
            projectedNetHourlyRate = null,
            netMarginPercent = null,
            netProfitPerMinute = null,
            passedMinGrossPerKm = null,
            passedTargetNetPerHour = null,
            passedStrictPickup = null,
            destinationConvenience = destinationConvenience,
            reasons = reasons,
            evaluationTimeMicros = elapsedMicros,
            isParseError = true,
            grossFarePerPickupKm = null
        )
    }

    private fun evaluateDestination(
        destination: String?,
        rules: ProfitabilityRules
    ): DestinationConvenience {
        if (destination.isNullOrBlank()) return DestinationConvenience.NEUTRA
        val lowerDest = destination.lowercase(Locale.ROOT)
        val avoided = splitZones(rules.avoidedDestinationZones)
        if (avoided.any { lowerDest.contains(it) }) {
            return DestinationConvenience.DESFAVORABLE
        }
        val preferred = splitZones(rules.preferredDestinationZones)
        if (preferred.any { lowerDest.contains(it) }) {
            return DestinationConvenience.FAVORABLE
        }
        return DestinationConvenience.NEUTRA
    }

    private fun splitZones(raw: String): List<String> {
        return raw.split(",", ";", "\n")
            .map { it.trim().lowercase(Locale.ROOT) }
            .filter { it.length >= 3 }
    }

    private fun resolveVerdict(
        hasAllCoreData: Boolean,
        netProfit: Double?,
        /** Tarifa efectiva por km (ya descontada la comisión) usada para las reglas. */
        farePerKmForRules: Double?,
        netPerHour: Double?,
        pickupKm: Double?,
        pickupMinutes: Int?,
        passedGrossPerKm: Boolean?,
        passedNetPerHour: Boolean?,
        passedStrictPickup: Boolean?,
        destinationConvenience: DestinationConvenience,
        rules: ProfitabilityRules
    ): ProfitabilityVerdict {
        if (!hasAllCoreData || netProfit == null || farePerKmForRules == null || netPerHour == null) {
            return ProfitabilityVerdict.DATOS_INSUFICIENTES
        }

        if (netProfit <= 0.0) {
            return ProfitabilityVerdict.NO_RENTABLE
        }

        // Piso absoluto: un viaje corto con bono fijo puede tener Rkm alto y dejar poco dinero real.
        val belowAbsoluteFloor = rules.minAbsoluteNetProfit > 0.0 &&
            netProfit < rules.minAbsoluteNetProfit

        val allCorePassed = passedGrossPerKm == true &&
            passedNetPerHour == true &&
            passedStrictPickup != false &&
            destinationConvenience != DestinationConvenience.DESFAVORABLE &&
            !belowAbsoluteFloor

        if (allCorePassed) {
            return ProfitabilityVerdict.RENTABLE
        }

        // Límites de seguridad: por debajo del 80% de objetivos económicos o recogida muy excedida (>125%)
        val severeAbsoluteFloorFail = rules.minAbsoluteNetProfit > 0.0 &&
            netProfit < rules.minAbsoluteNetProfit * 0.50
        val severeGrossFail = rules.minGrossFarePerKm > 0.0 && farePerKmForRules < rules.minGrossFarePerKm * 0.80
        val severeHourFail = rules.targetNetProfitPerHour > 0.0 && netPerHour < rules.targetNetProfitPerHour * 0.80
        val severePickupDistFail = pickupKm != null && rules.maxPickupDistanceKm > 0.0 && pickupKm > rules.maxPickupDistanceKm * 1.25
        // Derivado de la regla configurable: si el conductor amplía el buffer de seguridad,
        // el umbral "muy excedido" se amplía con él (antes era un +3 fijo desconectado).
        val severePickupTimeFail = pickupMinutes != null && rules.maxPickupTimeMinutes > 0 &&
            pickupMinutes > (rules.maxPickupTimeMinutes + rules.safetyBufferMinutes.coerceAtLeast(0))

        val failedCount = listOf(
            passedGrossPerKm == false,
            passedNetPerHour == false,
            passedStrictPickup == false,
            destinationConvenience == DestinationConvenience.DESFAVORABLE
        ).count { it }

        return if (severeAbsoluteFloorFail || severeGrossFail || severeHourFail ||
            severePickupDistFail || severePickupTimeFail || failedCount >= 2
        ) {
            ProfitabilityVerdict.NO_RENTABLE
        } else {
            ProfitabilityVerdict.REGULAR
        }
    }

    private fun fmt(currency: String, value: Double): String {
        val sign = if (value < 0) "-" else ""
        val absVal = abs(value)
        return if (absVal >= 1000.0) {
            String.format(Locale.US, "%s%s%,.0f", sign, currency, absVal).replace(",", ".")
        } else {
            String.format(Locale.US, "%s%s%.2f", sign, currency, absVal)
        }
    }

    companion object {
        const val MIN_COHERENT_TOTAL_DISTANCE_KM = 0.30
        const val MAX_COHERENT_FARE_PER_KM = 20_000.0
        const val MAX_COHERENT_HOURLY_RATE = 250_000.0
    }
}
