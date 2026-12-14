package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.ProfitabilityRules
import com.example.ui.theme.CockpitBorder
import com.example.ui.theme.CockpitSurface
import com.example.ui.theme.CrimsonAlert
import com.example.ui.theme.CrimsonAlertDark
import com.example.ui.theme.ElectricAmber
import com.example.ui.theme.IceCyan
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.ObsidianBackground
import com.example.ui.theme.SignalEmerald
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun RulesScreen(
    rules: ProfitabilityRules,
    validationError: String?,
    onSaveRules: (ProfitabilityRules, () -> Unit) -> Unit,
    onResetDefaults: (() -> Unit) -> Unit,
    onClearError: () -> Unit,
    modifier: Modifier = Modifier
) {
    var vehicleName by remember { mutableStateOf(rules.vehicleName) }
    var fuelEffText by remember { mutableStateOf(formatNum(rules.fuelEfficiencyKmPerGallon)) }
    var costPerKmText by remember { mutableStateOf(formatNum(rules.operatingCostPerKm)) }
    var minGrossPerKmText by remember { mutableStateOf(formatNum(rules.minGrossFarePerKm)) }
    var targetNetPerHourText by remember { mutableStateOf(formatNum(rules.targetNetProfitPerHour)) }
    var deductionPctText by remember { mutableStateOf(formatNum(rules.platformDeductionPercent)) }
    var maxPickupKmText by remember { mutableStateOf(formatNum(rules.maxPickupDistanceKm)) }
    var maxPickupMinText by remember { mutableStateOf(rules.maxPickupTimeMinutes.toString()) }
    var safetyBufferText by remember { mutableStateOf(rules.safetyBufferMinutes.toString()) }
    var minOcrConfidence by remember { mutableFloatStateOf(rules.minOcrConfidence) }
    var persistentOverlay by remember { mutableStateOf(rules.overlayPersistentWhileActive) }
    var autoHideSec by remember { mutableIntStateOf(rules.overlayAutoHideSeconds) }
    var maxOfferAgeSec by remember { mutableIntStateOf(rules.maxOfferAgeSeconds) }
    var uberEnabled by remember { mutableStateOf(rules.uberEnabled) }
    var inDriveEnabled by remember { mutableStateOf(rules.inDriveEnabled) }
    var preferredZones by remember { mutableStateOf(rules.preferredDestinationZones) }
    var avoidedZones by remember { mutableStateOf(rules.avoidedDestinationZones) }
    var savedBanner by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(rules) {
        vehicleName = rules.vehicleName
        fuelEffText = formatNum(rules.fuelEfficiencyKmPerGallon)
        costPerKmText = formatNum(rules.operatingCostPerKm)
        minGrossPerKmText = formatNum(rules.minGrossFarePerKm)
        targetNetPerHourText = formatNum(rules.targetNetProfitPerHour)
        deductionPctText = formatNum(rules.platformDeductionPercent)
        maxPickupKmText = formatNum(rules.maxPickupDistanceKm)
        maxPickupMinText = rules.maxPickupTimeMinutes.toString()
        safetyBufferText = rules.safetyBufferMinutes.toString()
        minOcrConfidence = rules.minOcrConfidence
        persistentOverlay = rules.overlayPersistentWhileActive
        autoHideSec = rules.overlayAutoHideSeconds
        maxOfferAgeSec = rules.maxOfferAgeSeconds
        uberEnabled = rules.uberEnabled
        inDriveEnabled = rules.inDriveEnabled
        preferredZones = rules.preferredDestinationZones
        avoidedZones = rules.avoidedDestinationZones
    }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 680.dp),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "Reglas del Conductor",
                        style = MaterialTheme.typography.headlineSmall,
                        color = TextPrimary
                    )
                    Text(
                        text = "Parámetros económicos base Chevrolet Tracker 2014 1.8 (34 km/galón) editables y persistidos en DataStore.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                }
            }

            if (!validationError.isNullOrBlank()) {
                item {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        color = CrimsonAlertDark,
                        border = BorderStroke(1.dp, CrimsonAlert)
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Filled.ErrorOutline, contentDescription = null, tint = CrimsonAlert)
                            Text(text = validationError, style = MaterialTheme.typography.bodySmall, color = TextPrimary)
                        }
                    }
                }
            }

            // Perfil del vehículo y plataformas activas
            item {
                RuleCardSection(
                    icon = Icons.Filled.DirectionsCar,
                    title = "VEHÍCULO Y PLATAFORMAS ACTIVAS",
                    accent = IceCyan
                ) {
                    RuleTextField(
                        label = "Vehículo de referencia",
                        value = vehicleName,
                        onValueChange = { vehicleName = it; savedBanner = null; onClearError() },
                        testTag = "rule_vehicle_name_input"
                    )
                    RuleNumberField(
                        label = "Rendimiento combustible (km/galón)",
                        helper = "Referencia inicial: 34 km/galón.",
                        value = fuelEffText,
                        onValueChange = { fuelEffText = it; savedBanner = null; onClearError() },
                        testTag = "rule_fuel_eff_input"
                    )
                    HorizontalDivider(color = CockpitBorder)
                    RuleToggleRow(
                        title = "Monitorear Uber Driver",
                        subtitle = "Paquete de referencia: com.ubercab.driver",
                        checked = uberEnabled,
                        onCheckedChange = { uberEnabled = it; savedBanner = null; onClearError() },
                        testTag = "rule_uber_enabled_switch"
                    )
                    RuleToggleRow(
                        title = "Monitorear inDrive",
                        subtitle = "Paquete de referencia: sinet.startup.inDriver",
                        checked = inDriveEnabled,
                        onCheckedChange = { inDriveEnabled = it; savedBanner = null; onClearError() },
                        testTag = "rule_indrive_enabled_switch"
                    )
                }
            }

            // Parámetros económicos obligatorios
            item {
                RuleCardSection(
                    icon = Icons.Filled.Tune,
                    title = "UMBRALES ECONÓMICOS Y RECOGIDA ESTRICTA",
                    accent = ElectricAmber
                ) {
                    RuleNumberField(
                        label = "Costo operacional por km (COP/km)",
                        helper = "Base Tracker 2014: $650 COP/km (C = D × costo).",
                        value = costPerKmText,
                        onValueChange = { costPerKmText = it; savedBanner = null; onClearError() },
                        testTag = "rule_operating_cost_input"
                    )
                    RuleNumberField(
                        label = "Valor bruto mínimo por km (COP/km)",
                        helper = "Base: $1.500 COP/km sobre distancia total D.",
                        value = minGrossPerKmText,
                        onValueChange = { minGrossPerKmText = it; savedBanner = null; onClearError() },
                        testTag = "rule_min_per_km_input"
                    )
                    RuleNumberField(
                        label = "Ganancia neta mínima por hora (COP/h)",
                        helper = "Base: $14.000 COP/h calculado con Rh = G / (t_eff / 60).",
                        value = targetNetPerHourText,
                        onValueChange = { targetNetPerHourText = it; savedBanner = null; onClearError() },
                        testTag = "rule_min_per_hour_input"
                    )
                    RuleNumberField(
                        label = "Deducción adicional plataforma (%)",
                        helper = "Deja en 0% si la app ya muestra tu ingreso neto. Evita descontar comisiones dos veces.",
                        value = deductionPctText,
                        onValueChange = { deductionPctText = it; savedBanner = null; onClearError() },
                        testTag = "rule_deduction_pct_input"
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(modifier = Modifier.weight(1f)) {
                            RuleNumberField(
                                label = "Recogida máx (km)",
                                helper = "Criterio estricto",
                                value = maxPickupKmText,
                                onValueChange = { maxPickupKmText = it; savedBanner = null; onClearError() },
                                testTag = "rule_max_pickup_input"
                            )
                        }
                        Box(modifier = Modifier.weight(1f)) {
                            RuleNumberField(
                                label = "Recogida máx (min)",
                                helper = "Límite en minutos",
                                value = maxPickupMinText,
                                onValueChange = { maxPickupMinText = it; savedBanner = null; onClearError() },
                                testTag = "rule_max_pickup_min_input"
                            )
                        }
                    }
                    RuleNumberField(
                        label = "Tiempo adicional de seguridad (minutos)",
                        helper = "Base: 3 minutos sumados al tiempo total (espera/tráfico).",
                        value = safetyBufferText,
                        onValueChange = { safetyBufferText = it; savedBanner = null; onClearError() },
                        testTag = "rule_safety_buffer_input"
                    )
                    RuleTextField(
                        label = "Zonas de destino preferidas (separadas por coma)",
                        value = preferredZones,
                        onValueChange = { preferredZones = it; savedBanner = null },
                        testTag = "rule_preferred_zones_input"
                    )
                    RuleTextField(
                        label = "Zonas de destino a evitar (baja rotación)",
                        value = avoidedZones,
                        onValueChange = { avoidedZones = it; savedBanner = null },
                        testTag = "rule_avoided_zones_input"
                    )
                }
            }

            // Comportamiento del overlay, confianza OCR y vigencia de ofertas
            item {
                RuleCardSection(
                    icon = Icons.Filled.Timer,
                    title = "OCR, OVERLAY Y ANTIGÜEDAD COMPARABLE",
                    accent = IceCyan
                ) {
                    Column {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Confianza mínima OCR", style = MaterialTheme.typography.titleSmall, color = TextPrimary)
                            Text("${(minOcrConfidence * 100).roundToInt()}%", fontFamily = MonoFontFamily, color = ElectricAmber)
                        }
                        Slider(
                            value = minOcrConfidence,
                            onValueChange = { minOcrConfidence = it; savedBanner = null },
                            valueRange = 0.25f..0.90f,
                            colors = SliderDefaults.colors(thumbColor = ElectricAmber, activeTrackColor = ElectricAmber)
                        )
                    }

                    Column {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Antigüedad máxima comparable", style = MaterialTheme.typography.titleSmall, color = TextPrimary)
                            Text("${maxOfferAgeSec} s", fontFamily = MonoFontFamily, color = IceCyan)
                        }
                        Text(
                            text = "Las ofertas que superen este tiempo pasan a VENCIDA y se excluyen del comparador.",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextMuted
                        )
                        Slider(
                            value = maxOfferAgeSec.toFloat(),
                            onValueChange = { maxOfferAgeSec = (it / 5f).roundToInt() * 5; savedBanner = null },
                            valueRange = 15f..120f,
                            colors = SliderDefaults.colors(thumbColor = IceCyan, activeTrackColor = IceCyan)
                        )
                    }

                    HorizontalDivider(color = CockpitBorder)

                    RuleToggleRow(
                        title = "Mantener overlay mientras la oferta esté vigente",
                        subtitle = "Los 3s son meta de cálculo, no de cierre. Desactívalo solo si deseas cierre automático.",
                        checked = persistentOverlay,
                        onCheckedChange = { persistentOverlay = it; savedBanner = null },
                        testTag = "rule_overlay_persistent_switch"
                    )

                    if (!persistentOverlay) {
                        Column {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("Cierre automático opcional", style = MaterialTheme.typography.titleSmall, color = TextPrimary)
                                Text("${autoHideSec.coerceAtLeast(5)} s", fontFamily = MonoFontFamily, color = ElectricAmber)
                            }
                            Slider(
                                value = autoHideSec.coerceAtLeast(5).toFloat(),
                                onValueChange = { autoHideSec = it.roundToInt(); savedBanner = null },
                                valueRange = 5f..30f,
                                colors = SliderDefaults.colors(thumbColor = ElectricAmber, activeTrackColor = ElectricAmber)
                            )
                        }
                    }
                }
            }

            // Botones Guardar y RESTABLECER CONFIGURACIÓN
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            val candidate = ProfitabilityRules(
                                vehicleName = vehicleName.trim(),
                                fuelEfficiencyKmPerGallon = parseDouble(fuelEffText, rules.fuelEfficiencyKmPerGallon),
                                operatingCostPerKm = parseDouble(costPerKmText, rules.operatingCostPerKm),
                                minGrossFarePerKm = parseDouble(minGrossPerKmText, rules.minGrossFarePerKm),
                                targetNetProfitPerHour = parseDouble(targetNetPerHourText, rules.targetNetProfitPerHour),
                                safetyBufferMinutes = safetyBufferText.toIntOrNull() ?: rules.safetyBufferMinutes,
                                maxPickupDistanceKm = parseDouble(maxPickupKmText, rules.maxPickupDistanceKm),
                                maxPickupTimeMinutes = maxPickupMinText.toIntOrNull() ?: rules.maxPickupTimeMinutes,
                                platformDeductionPercent = parseDouble(deductionPctText, rules.platformDeductionPercent),
                                minOcrConfidence = minOcrConfidence,
                                overlayPersistentWhileActive = persistentOverlay,
                                overlayAutoHideSeconds = if (persistentOverlay) 0 else autoHideSec.coerceAtLeast(5),
                                maxOfferAgeSeconds = maxOfferAgeSec,
                                uberEnabled = uberEnabled,
                                inDriveEnabled = inDriveEnabled,
                                preferredDestinationZones = preferredZones,
                                avoidedDestinationZones = avoidedZones
                            )
                            onSaveRules(candidate) {
                                savedBanner = "Configuración validada y guardada en DataStore."
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 52.dp)
                            .testTag("save_rules_button"),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = ElectricAmber,
                            contentColor = ObsidianBackground
                        )
                    ) {
                        Icon(Icons.Filled.Save, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("GUARDAR REGLAS", style = MaterialTheme.typography.labelLarge)
                    }

                    OutlinedButton(
                        onClick = {
                            onResetDefaults {
                                savedBanner = "Configuración restablecida a Chevrolet Tracker 2014 1.8 ($650/km, $1.500/km, $14.000/h)."
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("reset_rules_button"),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, CockpitBorder),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = TextSecondary)
                    ) {
                        Icon(Icons.Filled.RestartAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("RESTABLECER CONFIGURACIÓN", style = MaterialTheme.typography.labelMedium)
                    }

                    if (!savedBanner.isNullOrBlank()) {
                        Text(
                            text = savedBanner!!,
                            style = MaterialTheme.typography.bodySmall,
                            color = SignalEmerald
                        )
                    }
                }
            }

            item {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    color = CockpitSurface,
                    border = BorderStroke(1.dp, SignalEmerald.copy(alpha = 0.5f))
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(Icons.Filled.Security, contentDescription = null, tint = SignalEmerald)
                        Text(
                            text = "Modo seguro permanente: sin pulsaciones automáticas, sin negociación automática y sin interceptación de red.",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(12.dp)) }
        }
    }
}

@Composable
private fun RuleCardSection(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    accent: androidx.compose.ui.graphics.Color,
    content: @Composable () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = CockpitSurface,
        border = BorderStroke(1.dp, CockpitBorder)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(18.dp))
                Text(text = title, style = MaterialTheme.typography.labelMedium, color = accent)
            }
            content()
        }
    }
}

@Composable
private fun RuleToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.titleSmall, color = TextPrimary)
            Text(text = subtitle, style = MaterialTheme.typography.bodySmall, color = TextMuted)
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(testTag),
            colors = SwitchDefaults.colors(
                checkedThumbColor = ObsidianBackground,
                checkedTrackColor = ElectricAmber
            )
        )
    }
}

@Composable
private fun RuleNumberField(
    label: String,
    helper: String,
    value: String,
    onValueChange: (String) -> Unit,
    testTag: String
) {
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        OutlinedTextField(
            value = value,
            onValueChange = { raw ->
                onValueChange(raw.filter { it.isDigit() || it == '.' || it == ',' })
            },
            modifier = Modifier
                .fillMaxWidth()
                .testTag(testTag),
            singleLine = true,
            label = { Text(label) },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            textStyle = TextStyle(
                fontFamily = MonoFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 15.sp,
                color = TextPrimary
            ),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = ElectricAmber,
                unfocusedBorderColor = CockpitBorder,
                focusedContainerColor = ObsidianBackground,
                unfocusedContainerColor = ObsidianBackground,
                focusedLabelColor = ElectricAmber,
                unfocusedLabelColor = TextSecondary
            ),
            shape = RoundedCornerShape(12.dp)
        )
        Text(text = helper, style = MaterialTheme.typography.bodySmall, color = TextMuted)
    }
}

@Composable
private fun RuleTextField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    testTag: String
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = Modifier
            .fillMaxWidth()
            .testTag(testTag),
        singleLine = true,
        label = { Text(label) },
        textStyle = TextStyle(fontSize = 14.sp, color = TextPrimary),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = ElectricAmber,
            unfocusedBorderColor = CockpitBorder,
            focusedContainerColor = ObsidianBackground,
            unfocusedContainerColor = ObsidianBackground,
            focusedLabelColor = ElectricAmber,
            unfocusedLabelColor = TextSecondary
        ),
        shape = RoundedCornerShape(12.dp)
    )
}

private fun formatNum(value: Double): String {
    return if (value % 1.0 == 0.0) {
        String.format(Locale.US, "%.0f", value)
    } else {
        String.format(Locale.US, "%.2f", value)
    }
}

private fun parseDouble(text: String, fallback: Double): Double {
    return text.replace(',', '.').toDoubleOrNull() ?: fallback
}
