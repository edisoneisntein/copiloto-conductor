package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CompareArrows
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.model.CaptureSource
import com.example.model.ConfidenceLevel
import com.example.model.OfferData
import com.example.model.RidePlatform
import com.example.profitability.ComparisonDecision
import com.example.profitability.MultiPlatformComparison
import com.example.profitability.PlatformOfferSnapshot
import com.example.profitability.ProfitabilityEvaluation
import com.example.profitability.ProfitabilityVerdict
import com.example.ui.theme.CockpitBorder
import com.example.ui.theme.CockpitSurface
import com.example.ui.theme.CockpitSurfaceElevated
import com.example.ui.theme.CrimsonAlert
import com.example.ui.theme.ElectricAmber
import com.example.ui.theme.IceCyan
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.ObsidianBackground
import com.example.ui.theme.SignalEmerald
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

val InDriveLime = Color(0xFFC1F11D)
val InsufficientGray = Color(0xFF94A3B8)

/** Semáforo oficial Fase 5: VERDE / AMARILLO / ROJO / GRIS */
fun verdictColor(verdict: ProfitabilityVerdict): Color = when (verdict) {
    ProfitabilityVerdict.RENTABLE -> SignalEmerald
    ProfitabilityVerdict.REGULAR -> ElectricAmber
    ProfitabilityVerdict.NO_RENTABLE -> CrimsonAlert
    ProfitabilityVerdict.DATOS_INSUFICIENTES -> InsufficientGray
}

fun platformAccent(platform: RidePlatform): Color = when (platform) {
    RidePlatform.UBER -> TextPrimary
    RidePlatform.INDRIVE -> InDriveLime
    RidePlatform.UNKNOWN -> TextSecondary
}

@Composable
fun OfferTelemetryCard(
    offer: OfferData,
    modifier: Modifier = Modifier,
    evaluation: ProfitabilityEvaluation? = null,
    initiallyExpandRaw: Boolean = false,
    onDelete: (() -> Unit)? = null
) {
    var showRawText by rememberSaveable(offer.id, offer.timestampMillis) {
        mutableStateOf(initiallyExpandRaw)
    }

    val confidenceColor = when (offer.confidenceLevel) {
        ConfidenceLevel.ALTA -> SignalEmerald
        ConfidenceLevel.MEDIA -> ElectricAmber
        ConfidenceLevel.BAJA -> CrimsonAlert
    }

    val sourceColor = when (offer.captureSource) {
        CaptureSource.ACCESSIBILITY -> SignalEmerald
        CaptureSource.OCR -> IceCyan
        CaptureSource.MANUAL_TEST -> ElectricAmber
    }

    val borderAccent = evaluation?.let { verdictColor(it.verdict) } ?: confidenceColor
    val notDetected = stringResource(R.string.status_not_detected)
    val currency = offer.currencySymbol ?: "$"

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("offer_telemetry_card"),
        shape = RoundedCornerShape(16.dp),
        color = CockpitSurface,
        border = BorderStroke(1.5.dp, borderAccent.copy(alpha = 0.65f))
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            // Cabecera: Plataforma + Fuente + Semáforo
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    BadgePill(
                        text = offer.ridePlatform.shortLabel,
                        accent = platformAccent(offer.ridePlatform),
                        filled = true
                    )
                    BadgePill(
                        text = offer.captureSource.labelEs.uppercase(Locale.ROOT),
                        accent = sourceColor,
                        filled = false
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (evaluation != null) {
                        SolidVerdictPill(verdict = evaluation.verdict)
                    } else {
                        BadgePill(
                            text = "${offer.confidenceLevel.labelEs.uppercase(Locale.ROOT)} ${(offer.confidenceScore * 100).toInt()}%",
                            accent = confidenceColor,
                            filled = true
                        )
                    }
                    if (onDelete != null) {
                        IconButton(
                            onClick = onDelete,
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("delete_offer_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Delete,
                                contentDescription = stringResource(R.string.cd_delete_offer),
                                tint = TextMuted
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Fila principal: Ganancia Neta (G) + Tarifa Bruta + Rkm / Rh / Margen
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (evaluation?.netProfit != null) "GANANCIA NETA (G)" else "TARIFA OFRECIDA",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextMuted
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    if (evaluation?.netProfit != null) {
                        Text(
                            text = formatCurrency(currency, evaluation.netProfit),
                            fontFamily = MonoFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 26.sp,
                            color = verdictColor(evaluation.verdict)
                        )
                        val gross = offer.offeredFare?.let { formatCurrency(currency, it) } ?: notDetected
                        val cost = evaluation.estimatedOperatingCost?.let { formatCurrency(currency, it) } ?: "—"
                        Text(
                            text = "Tarifa $gross · Costo -$cost",
                            fontFamily = MonoFontFamily,
                            fontSize = 11.sp,
                            color = TextSecondary
                        )
                    } else {
                        Text(
                            text = offer.offeredFare?.let { formatCurrency(currency, it) } ?: notDetected,
                            fontFamily = MonoFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = if (offer.offeredFare != null) 26.sp else 18.sp,
                            color = if (offer.offeredFare != null) ElectricAmber else CrimsonAlert
                        )
                    }
                }

                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = "Rkm NETO · Rh NETO",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextMuted
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        MetricChip(
                            label = evaluation?.netProfitPerKm?.let { "${formatCurrency(currency, it)}/km" }
                                ?: offer.farePerKm?.let { "${formatCurrency(currency, it)}/km" }
                                ?: "—/km",
                            accent = when (evaluation?.passedMinGrossPerKm) {
                                true -> SignalEmerald
                                false -> CrimsonAlert
                                null -> InsufficientGray
                            }
                        )
                        MetricChip(
                            label = evaluation?.projectedNetHourlyRate?.let { "${formatCurrency(currency, it)}/h" }
                                ?: "—/h",
                            accent = when (evaluation?.passedTargetNetPerHour) {
                                true -> SignalEmerald
                                false -> CrimsonAlert
                                null -> InsufficientGray
                            }
                        )
                    }
                    if (evaluation?.netMarginPercent != null || evaluation?.netProfitPerMinute != null) {
                        Spacer(modifier = Modifier.height(4.dp))
                        val marginTxt = evaluation.netMarginPercent?.let { "M ${String.format(Locale.US, "%.1f%%", it)}" } ?: ""
                        val perMinTxt = evaluation.netProfitPerMinute?.let { "${formatCurrency(currency, it)}/min" } ?: ""
                        Text(
                            text = listOf(marginTxt, perMinTxt).filter { it.isNotBlank() }.joinToString(" · "),
                            fontFamily = MonoFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.sp,
                            color = IceCyan
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Cuadrícula 2x2 de métricas estructuradas
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                StructuredFieldCell(
                    label = "RECOGIDA",
                    value = buildString {
                        append(offer.pickupDistanceKm?.let { String.format(Locale.US, "%.2f km", it) } ?: notDetected)
                        offer.pickupTimeMinutes?.let { append(" (${it}m)") }
                    },
                    isMissing = offer.pickupDistanceKm == null,
                    warningHighlight = evaluation?.passedStrictPickup == false,
                    modifier = Modifier.weight(1f)
                )
                StructuredFieldCell(
                    label = "VIAJE",
                    value = buildString {
                        append(offer.tripDistanceKm?.let { String.format(Locale.US, "%.2f km", it) } ?: notDetected)
                        offer.tripTimeMinutes?.let { append(" (${it}m)") }
                    },
                    isMissing = offer.tripDistanceKm == null,
                    modifier = Modifier.weight(1f)
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                StructuredFieldCell(
                    label = "TOTAL D · TIEMPO",
                    value = buildString {
                        append(evaluation?.totalDistanceKm?.let { String.format(Locale.US, "%.1f km", it) }
                            ?: offer.totalDistanceKm?.let { String.format(Locale.US, "%.1f km*", it) }
                            ?: "N/D")
                        append(" · ")
                        append(evaluation?.effectiveTimeMinutes?.let { "${it}m eff" }
                            ?: offer.totalTimeMinutes?.let { "${it}m" }
                            ?: "N/D")
                    },
                    isMissing = offer.totalDistanceKm == null && offer.totalTimeMinutes == null,
                    modifier = Modifier.weight(1f)
                )
                StructuredFieldCell(
                    label = "CONFIANZA · ESTADO",
                    value = "${(offer.confidenceScore * 100).toInt()}% · ${offer.completeness.labelEs}",
                    isMissing = false,
                    modifier = Modifier.weight(1f)
                )
            }

            if (evaluation != null && evaluation.reasons.isNotEmpty()) {
                Spacer(modifier = Modifier.height(10.dp))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(CockpitSurfaceElevated)
                        .border(1.dp, CockpitBorder, RoundedCornerShape(10.dp))
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Text(
                        text = "MOTOR ECONÓMICO (${evaluation.evaluationTimeMicros} µs · ${offer.status.labelEs.uppercase(Locale.ROOT)})",
                        style = MaterialTheme.typography.labelSmall,
                        color = IceCyan
                    )
                    evaluation.reasons.forEach { reason ->
                        Text(
                            text = "• $reason",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
            HorizontalDivider(color = CockpitBorder)
            Spacer(modifier = Modifier.height(10.dp))

            RoutePointRow(
                icon = Icons.Filled.MyLocation,
                iconTint = SignalEmerald,
                label = "ORIGEN",
                value = offer.origin ?: notDetected,
                isMissing = offer.origin == null
            )
            Spacer(modifier = Modifier.height(8.dp))
            RoutePointRow(
                icon = Icons.Filled.LocationOn,
                iconTint = ElectricAmber,
                label = "DESTINO",
                value = offer.destination ?: notDetected,
                isMissing = offer.destination == null
            )

            if (offer.parserDiagnostics.isNotBlank()) {
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Schedule,
                        contentDescription = null,
                        tint = TextMuted,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = offer.parserDiagnostics,
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(CockpitSurfaceElevated)
                    .clickable { showRawText = !showRawText }
                    .padding(horizontal = 12.dp, vertical = 10.dp)
                    .testTag("toggle_raw_text_row"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = if (showRawText) "OCULTAR TEXTO ORIGINAL" else "VER TEXTO ORIGINAL CAPTURADO",
                    style = MaterialTheme.typography.labelMedium,
                    color = IceCyan
                )
                Icon(
                    imageVector = if (showRawText) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                    contentDescription = null,
                    tint = IceCyan
                )
            }

            AnimatedVisibility(visible = showRawText) {
                Box(
                    modifier = Modifier
                        .padding(top = 8.dp)
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(ObsidianBackground)
                        .border(1.dp, CockpitBorder, RoundedCornerShape(10.dp))
                        .padding(12.dp)
                ) {
                    Text(
                        text = offer.rawText.ifBlank { "(Sin texto crudo disponible)" },
                        fontFamily = MonoFontFamily,
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                        color = TextSecondary
                    )
                }
            }
        }
    }
}

@Composable
fun MultiPlatformComparisonCard(
    comparison: MultiPlatformComparison,
    modifier: Modifier = Modifier
) {
    val headerAccent = when (comparison.decision) {
        ComparisonDecision.RECOMMEND_UBER, ComparisonDecision.RECOMMEND_INDRIVE -> SignalEmerald
        ComparisonDecision.BOTH_UNPROFITABLE -> CrimsonAlert
        ComparisonDecision.INSUFFICIENT_DATA -> InsufficientGray
    }
    val currency = comparison.winnerEvaluation?.offer?.currencySymbol
        ?: comparison.uberEvaluation?.offer?.currencySymbol
        ?: comparison.inDriveEvaluation?.offer?.currencySymbol
        ?: "$"

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("multiplatform_comparison_card"),
        shape = RoundedCornerShape(16.dp),
        color = CockpitSurface,
        border = BorderStroke(1.5.dp, headerAccent.copy(alpha = 0.65f))
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.CompareArrows,
                        contentDescription = null,
                        tint = headerAccent,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = "COMPARADOR UBER vs INDRIVE",
                        style = MaterialTheme.typography.labelMedium,
                        color = headerAccent
                    )
                }
                BadgePill(
                    text = comparison.decision.labelEs,
                    accent = headerAccent,
                    filled = true
                )
            }

            Text(
                text = comparison.comparisonSummary,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = TextPrimary
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                comparison.uberSnapshot?.let { snap ->
                    PlatformMiniCompareBox(
                        snapshot = snap,
                        isWinner = comparison.winnerPlatform == RidePlatform.UBER,
                        currency = currency,
                        modifier = Modifier.weight(1f)
                    )
                }
                comparison.inDriveSnapshot?.let { snap ->
                    PlatformMiniCompareBox(
                        snapshot = snap,
                        isWinner = comparison.winnerPlatform == RidePlatform.INDRIVE,
                        currency = currency,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

@Composable
private fun PlatformMiniCompareBox(
    snapshot: PlatformOfferSnapshot,
    isWinner: Boolean,
    currency: String,
    modifier: Modifier = Modifier
) {
    val eval = snapshot.evaluation
    val border = when {
        snapshot.isExpired -> InsufficientGray.copy(alpha = 0.45f)
        isWinner -> SignalEmerald
        else -> CockpitBorder
    }

    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(CockpitSurfaceElevated)
            .border(if (isWinner && !snapshot.isExpired) 1.5.dp else 1.dp, border, RoundedCornerShape(12.dp))
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = snapshot.platform.shortLabel,
                style = MaterialTheme.typography.labelMedium,
                color = if (snapshot.isExpired) InsufficientGray else platformAccent(snapshot.platform)
            )
            Text(
                text = if (snapshot.isExpired) "VENCIDA (${snapshot.ageSeconds}s)" else eval.verdict.labelEs,
                style = MaterialTheme.typography.labelSmall,
                color = if (snapshot.isExpired) InsufficientGray else verdictColor(eval.verdict)
            )
        }
        Text(
            text = eval.netProfitPerMinute?.let { "${formatCurrency(currency, it)}/min" } ?: "—/min",
            fontFamily = MonoFontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 15.sp,
            color = when {
                snapshot.isExpired -> InsufficientGray
                isWinner -> SignalEmerald
                else -> TextPrimary
            }
        )
        Text(
            text = "Neta: ${eval.netProfit?.let { formatCurrency(currency, it) } ?: "N/D"}",
            fontFamily = MonoFontFamily,
            fontSize = 11.sp,
            color = TextSecondary
        )
        Text(
            text = "Rkm ${eval.netProfitPerKm?.let { formatCurrency(currency, it) } ?: "—"} · ${eval.effectiveTimeMinutes?.let { "${it}m" } ?: "—"}",
            fontFamily = MonoFontFamily,
            fontSize = 11.sp,
            color = TextMuted
        )
    }
}

@Composable
fun SolidVerdictPill(verdict: ProfitabilityVerdict) {
    val bg = verdictColor(verdict)
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(bg)
            .padding(horizontal = 9.dp, vertical = 4.dp)
    ) {
        Text(
            text = verdict.labelEs,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = ObsidianBackground
        )
    }
}

@Composable
fun BadgePill(
    text: String,
    accent: Color,
    filled: Boolean,
    modifier: Modifier = Modifier
) {
    val bg = if (filled) accent.copy(alpha = 0.16f) else Color.Transparent
    val border = accent.copy(alpha = if (filled) 0.5f else 0.35f)
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .background(bg)
            .border(1.dp, border, RoundedCornerShape(6.dp))
            .padding(horizontal = 8.dp, vertical = 4.dp)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = accent,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun MetricChip(label: String, accent: Color) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(accent.copy(alpha = 0.14f))
            .border(1.dp, accent.copy(alpha = 0.45f), RoundedCornerShape(8.dp))
            .padding(horizontal = 8.dp, vertical = 4.dp)
    ) {
        Text(
            text = label,
            fontFamily = MonoFontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 11.5.sp,
            color = accent
        )
    }
}

@Composable
private fun StructuredFieldCell(
    label: String,
    value: String,
    isMissing: Boolean,
    warningHighlight: Boolean = false,
    modifier: Modifier = Modifier
) {
    val borderColor = if (warningHighlight) CrimsonAlert.copy(alpha = 0.6f) else CockpitBorder
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(CockpitSurfaceElevated)
            .border(1.dp, borderColor, RoundedCornerShape(10.dp))
            .padding(10.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = TextMuted
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = value,
            fontFamily = MonoFontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 13.sp,
            color = when {
                warningHighlight -> CrimsonAlert
                isMissing -> TextMuted
                else -> TextPrimary
            },
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun RoutePointRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    iconTint: Color,
    label: String,
    value: String,
    isMissing: Boolean
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = if (isMissing) TextMuted else iconTint,
            modifier = Modifier
                .padding(top = 2.dp)
                .size(16.dp)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = TextMuted
            )
            Text(
                text = value,
                style = MaterialTheme.typography.bodyMedium,
                color = if (isMissing) TextMuted else TextPrimary,
                fontWeight = if (isMissing) FontWeight.Normal else FontWeight.Medium
            )
        }
    }
}

fun formatCurrency(symbol: String, value: Double): String {
    val sign = if (value < 0) "-" else ""
    val absVal = abs(value)
    return if (absVal >= 1000.0) {
        String.format(Locale.US, "%s%s%,.0f", sign, symbol, absVal).replace(",", ".")
    } else {
        String.format(Locale.US, "%s%s%.2f", sign, symbol, absVal)
    }
}

fun formatTimestamp(millis: Long): String {
    val sdf = SimpleDateFormat("dd/MM HH:mm:ss", Locale.getDefault())
    return sdf.format(Date(millis))
}
