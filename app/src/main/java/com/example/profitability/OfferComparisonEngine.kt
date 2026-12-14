package com.example.profitability

import com.example.model.OfferData
import com.example.model.OfferStatus
import com.example.model.ProfitabilityRules
import com.example.model.RidePlatform
import java.util.Locale
import kotlin.math.abs

enum class ComparisonDecision(val labelEs: String) {
    RECOMMEND_UBER("PRIORIDAD UBER"),
    RECOMMEND_INDRIVE("PRIORIDAD INDRIVE"),
    BOTH_UNPROFITABLE("NINGUNA CUMPLE MÍNIMOS"),
    INSUFFICIENT_DATA("DATOS INSUFICIENTES")
}

data class PlatformOfferSnapshot(
    val platform: RidePlatform,
    val offer: OfferData,
    val evaluation: ProfitabilityEvaluation,
    val isExpired: Boolean,
    val ageSeconds: Long
)

data class MultiPlatformComparison(
    val uberSnapshot: PlatformOfferSnapshot?,
    val inDriveSnapshot: PlatformOfferSnapshot?,
    val decision: ComparisonDecision,
    val winnerPlatform: RidePlatform?,
    val winnerEvaluation: ProfitabilityEvaluation?,
    val runnerUpEvaluation: ProfitabilityEvaluation?,
    val netPerMinuteAdvantage: Double?,
    val comparisonSummary: String,
    val expiredOffersExcludedCount: Int
) {
    // Compatibilidad con componentes UI
    val uberEvaluation: ProfitabilityEvaluation? get() = uberSnapshot?.evaluation
    val inDriveEvaluation: ProfitabilityEvaluation? get() = inDriveSnapshot?.evaluation
}

/**
 * Motor dedicado de comparación multiplataforma Uber Driver vs inDrive.
 *
 * Reglas:
 * 1. Mantiene registro temporal de ofertas recientes y marca ofertas vencidas.
 * 2. Excluye ofertas vencidas de la recomendación activa.
 * 3. Objetivo del conductor: MAXIMIZAR INGRESOS. El semáforo sólo filtra (descarta DATOS_INSUFICIENTES
 *    y NO_RENTABLE); entre las ofertas elegibles gana la de MAYOR beneficio neto por minuto.
 *    Desempates: RENTABLE sobre REGULAR, luego Rkm, menor tiempo y menor recogida. Nunca gana solo
 *    la tarifa bruta ni un "RENTABLE" que rinde menos dinero por minuto.
 * 4. Las filas de lista de inDrive no compiten: son parciales y pueden desplazar a una solicitud abierta.
 * 5. Si existen dos ofertas activas simultáneas, expone ambas evaluaciones.
 * 6. Nunca realiza aceptación, rechazo ni negociación automática.
 */
class OfferComparisonEngine(
    private val calculator: ProfitabilityCalculator = ProfitabilityCalculator()
) {
    private val liveRegistry = LinkedHashMap<RidePlatform, OfferData>()

    @Synchronized
    fun recordDetectedOffer(offer: OfferData) {
        if (offer.ridePlatform == RidePlatform.UBER || offer.ridePlatform == RidePlatform.INDRIVE) {
            liveRegistry[offer.ridePlatform] = offer
        }
    }

    @Synchronized
    fun clearRegistry() {
        liveRegistry.clear()
    }

    @Synchronized
    fun compareFromRegistry(
        rules: ProfitabilityRules,
        nowMillis: Long = System.currentTimeMillis()
    ): MultiPlatformComparison? {
        if (liveRegistry.isEmpty()) return null
        return compareOffers(liveRegistry.values.toList(), rules, nowMillis)
    }

    fun compareOffers(
        offers: List<OfferData>,
        rules: ProfitabilityRules,
        nowMillis: Long = System.currentTimeMillis()
    ): MultiPlatformComparison? {
        val sortedDesc = offers.sortedByDescending { it.timestampMillis }
        // Las filas de la lista de inDrive son parciales: no deben desplazar a una solicitud abierta con datos completos.
        val latestUber = sortedDesc.firstOrNull {
            it.ridePlatform == RidePlatform.UBER && it.hasMinimumOfferSignal(includeListPreviews = false)
        }
        val latestInDrive = sortedDesc.firstOrNull {
            it.ridePlatform == RidePlatform.INDRIVE && it.hasMinimumOfferSignal(includeListPreviews = false)
        }

        if (latestUber == null && latestInDrive == null) return null

        val uberSnap = latestUber?.let { buildSnapshot(RidePlatform.UBER, it, rules, nowMillis) }
        val inDriveSnap = latestInDrive?.let { buildSnapshot(RidePlatform.INDRIVE, it, rules, nowMillis) }

        // La comparativa existe únicamente entre Uber e inDrive; una sola plataforma no es comparación.
        if (uberSnap == null || inDriveSnap == null) return null

        val activeList = listOfNotNull(uberSnap, inDriveSnap).filter { !it.isExpired }
        val expiredCount = listOfNotNull(uberSnap, inDriveSnap).count { it.isExpired }

        if (activeList.isEmpty()) {
            return MultiPlatformComparison(
                uberSnapshot = uberSnap,
                inDriveSnapshot = inDriveSnap,
                decision = ComparisonDecision.INSUFFICIENT_DATA,
                winnerPlatform = null,
                winnerEvaluation = null,
                runnerUpEvaluation = null,
                netPerMinuteAdvantage = null,
                comparisonSummary = "Ofertas vencidas (> ${rules.maxOfferAgeSeconds}s): excluidas de la comparación activa.",
                expiredOffersExcludedCount = expiredCount
            )
        }

        // Objetivo: maximizar ingresos. Elegibilidad = datos completos y neto positivo.
        // REGULAR sigue siendo elegible: un fallo leve de regla puede rendir MÁS por minuto
        // que una oferta RENTABLE estricta. El semáforo es contexto, no criterio de desempate.
        val eligible = activeList.filter { isEligibleForIncome(it.evaluation.verdict) }

        if (eligible.isEmpty()) {
            val allUnprofitable = activeList.all {
                it.evaluation.verdict == ProfitabilityVerdict.NO_RENTABLE
            }
            val decision = if (allUnprofitable) {
                ComparisonDecision.BOTH_UNPROFITABLE
            } else {
                ComparisonDecision.INSUFFICIENT_DATA
            }
            return MultiPlatformComparison(
                uberSnapshot = uberSnap,
                inDriveSnapshot = inDriveSnap,
                decision = decision,
                winnerPlatform = null,
                winnerEvaluation = null,
                runnerUpEvaluation = null,
                netPerMinuteAdvantage = null,
                comparisonSummary = if (allUnprofitable) {
                    "Ninguna cumple tus mínimos económicos (ambas NO RENTABLES)."
                } else {
                    "DATOS INSUFICIENTES o pérdida en las ofertas vigentes: sin recomendación segura."
                },
                expiredOffersExcludedCount = expiredCount
            )
        }

        val ranked = eligible.sortedWith(incomeComparator)
        val winnerSnap = ranked.first()
        val runnerSnap = ranked.getOrNull(1)
        val decision = if (winnerSnap.platform == RidePlatform.UBER) {
            ComparisonDecision.RECOMMEND_UBER
        } else {
            ComparisonDecision.RECOMMEND_INDRIVE
        }

        val uEval = uberSnap.evaluation
        val iEval = inDriveSnap.evaluation
        val currency = uEval.offer.currencySymbol ?: iEval.offer.currencySymbol ?: "$"
        val deltaPerMin = if (uEval.netProfitPerMinute != null && iEval.netProfitPerMinute != null) {
            abs(uEval.netProfitPerMinute - iEval.netProfitPerMinute)
        } else {
            null
        }

        val summary = buildString {
            append("Prioridad ${winnerSnap.platform.shortLabel} (${winnerSnap.evaluation.verdict.labelEs})")
            if (runnerSnap != null) {
                val advantage = winnerSnap.evaluation.netProfitPerMinute?.let { w ->
                    runnerSnap.evaluation.netProfitPerMinute?.let { r -> w - r }
                }
                if (advantage != null && advantage >= 0.0) {
                    append(": +${fmt(currency, advantage)}/min de beneficio neto frente a ${runnerSnap.platform.shortLabel}")
                } else {
                    append(": mayor beneficio neto por minuto frente a ${runnerSnap.platform.shortLabel}")
                }
            } else {
                val otherLabel = if (winnerSnap.platform == RidePlatform.UBER) "inDrive" else "Uber"
                append(": única oferta vigente con datos suficientes; la de $otherLabel no es comparable")
            }
            winnerSnap.evaluation.netProfitPerMinute?.let { append(" · ${fmt(currency, it)}/min") }
            winnerSnap.evaluation.netProfitPerKm?.let { append(" · Rkm ${fmt(currency, it)}/km") }
            winnerSnap.evaluation.offer.pickupDistanceKm?.let {
                append(" · recogida ${String.format(Locale.US, "%.1f", it)} km")
            }
        }

        return MultiPlatformComparison(
            uberSnapshot = uberSnap,
            inDriveSnapshot = inDriveSnap,
            decision = decision,
            winnerPlatform = winnerSnap.platform,
            winnerEvaluation = winnerSnap.evaluation,
            runnerUpEvaluation = runnerSnap?.evaluation,
            netPerMinuteAdvantage = deltaPerMin,
            comparisonSummary = summary,
            expiredOffersExcludedCount = expiredCount
        )
    }

    fun comparePair(
        uberOffer: OfferData,
        inDriveOffer: OfferData,
        rules: ProfitabilityRules,
        nowMillis: Long = System.currentTimeMillis()
    ): MultiPlatformComparison {
        return compareOffers(listOf(uberOffer, inDriveOffer), rules, nowMillis)
            ?: MultiPlatformComparison(
                uberSnapshot = null,
                inDriveSnapshot = null,
                decision = ComparisonDecision.INSUFFICIENT_DATA,
                winnerPlatform = null,
                winnerEvaluation = null,
                runnerUpEvaluation = null,
                netPerMinuteAdvantage = null,
                comparisonSummary = "DATOS INSUFICIENTES: ninguna oferta tiene señal mínima comparable.",
                expiredOffersExcludedCount = 0
            )
    }

    private fun buildSnapshot(
        platform: RidePlatform,
        offer: OfferData,
        rules: ProfitabilityRules,
        nowMillis: Long
    ): PlatformOfferSnapshot {
        val expired = offer.isExpiredAt(nowMillis, rules.maxOfferAgeSeconds)
        val normalizedOffer = if (expired) offer.copy(status = OfferStatus.VENCIDA) else offer
        val ageSec = ((nowMillis - offer.timestampMillis) / 1000L).coerceAtLeast(0L)
        return PlatformOfferSnapshot(
            platform = platform,
            offer = normalizedOffer,
            evaluation = calculator.evaluate(normalizedOffer, rules),
            isExpired = expired,
            ageSeconds = ageSec
        )
    }

    private fun verdictPriority(verdict: ProfitabilityVerdict): Int = when (verdict) {
        ProfitabilityVerdict.RENTABLE -> 3
        ProfitabilityVerdict.REGULAR -> 2
        ProfitabilityVerdict.NO_RENTABLE -> 1
        ProfitabilityVerdict.DATOS_INSUFICIENTES -> 0
    }

    /** Sólo se descarta pérdida o falta de datos; REGULAR puede ganar si rinde más por minuto. */
    private fun isEligibleForIncome(verdict: ProfitabilityVerdict): Boolean =
        verdict == ProfitabilityVerdict.RENTABLE || verdict == ProfitabilityVerdict.REGULAR

    /**
     * Criterio de ingresos: beneficio neto por minuto (ya incluye el buffer de seguridad).
     * El semáforo es desempate tardío, nunca criterio principal.
     */
    private val incomeComparator = compareByDescending<PlatformOfferSnapshot> {
        it.evaluation.netProfitPerMinute ?: Double.NEGATIVE_INFINITY
    }
        .thenByDescending { verdictPriority(it.evaluation.verdict) }
        .thenByDescending { it.evaluation.netProfitPerKm ?: Double.NEGATIVE_INFINITY }
        .thenBy { it.evaluation.effectiveTimeMinutes ?: Int.MAX_VALUE }
        .thenBy { it.offer.pickupDistanceKm ?: Double.MAX_VALUE }

    private fun fmt(currency: String, value: Double): String {
        val absVal = abs(value)
        return if (absVal >= 1000.0) {
            String.format(Locale.US, "%s%,.0f", currency, absVal).replace(",", ".")
        } else {
            String.format(Locale.US, "%s%.2f", currency, absVal)
        }
    }
}
