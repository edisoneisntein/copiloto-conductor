package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.CompareArrows
import androidx.compose.material.icons.filled.PictureInPictureAlt
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Science
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.TestModeState
import com.example.ui.components.MultiPlatformComparisonCard
import com.example.ui.components.OfferTelemetryCard
import com.example.ui.theme.CockpitBorder
import com.example.ui.theme.CockpitSurface
import com.example.ui.theme.CockpitSurfaceElevated
import com.example.ui.theme.ElectricAmber
import com.example.ui.theme.ElectricAmberDark
import com.example.ui.theme.IceCyan
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.ObsidianBackground
import com.example.ui.theme.SignalEmerald
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

// Plantillas explícitamente ficticias en COP para validar parser y motor Chevrolet Tracker 2014 1.8.
private val TEST_SAMPLE_UBER_COP = """
UberX
Exclusivo
$18.500 COP
4.94 ★
4 min (1,2 km) de distancia
Calle 85 # 15-20, Chapinero
16 min (6,8 km) viaje
Aeropuerto Internacional El Dorado
Aceptar
""".trimIndent()

private val TEST_SAMPLE_INDRIVE_COP = """
inDrive
Pasajero ofrece $16.500 COP
Aceptar por $16.500
3 min (800 m) de ti
11 min (4,4 km) recorrido
Origen: Carrera 15 # 93-40
Destino: Centro Comercial Andino
Ofrece tu tarifa
$18.000  $19.000  $20.000
""".trimIndent()

private val TEST_SAMPLE_LOW_PROFIT_COP = """
UberX
$6.500 COP
9 min (3,8 km) de distancia
18 min (6,2 km) viaje
Avenida Boyacá # 12-40
Zona Industrial Sur
""".trimIndent()

private val TEST_SAMPLE_INCOMPLETE_COP = """
inDrive
Aceptar por $14.000 COP
18 min (7,0 km) recorrido
Destino: Portal Norte
""".trimIndent()

@Composable
fun TestModeScreen(
    state: TestModeState,
    canShowOverlay: Boolean,
    maxOfferAgeSeconds: Int,
    onInputChange: (String) -> Unit,
    onRunParser: () -> Unit,
    onRunDualComparison: (String, String) -> Unit,
    onPreviewInOverlay: () -> Unit,
    onClear: () -> Unit,
    onSaveResult: () -> Unit,
    modifier: Modifier = Modifier
) {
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
                        text = "Modo de Prueba (Datos Ficticios)",
                        style = MaterialTheme.typography.headlineSmall,
                        color = TextPrimary
                    )
                    Text(
                        text = "Valida localmente OfferParser, ProfitabilityCalculator (COP), OfferComparisonEngine y el overlay inteligente con texto ficticio.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                }
            }

            item {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    color = ElectricAmberDark,
                    border = BorderStroke(1.dp, ElectricAmber.copy(alpha = 0.5f))
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Science,
                            contentDescription = null,
                            tint = ElectricAmber
                        )
                        Text(
                            text = "Entorno de pruebas manuales (sin simulación en producción). La lectura real en Uber Driver e inDrive requiere verificación en dispositivo físico.",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextPrimary
                        )
                    }
                }
            }

            item {
                SectionHeader(title = "PLANTILLAS FICTICIAS DE PRUEBA (COP)")
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SampleFillChip("Uber Rentable") { onInputChange(TEST_SAMPLE_UBER_COP) }
                    SampleFillChip("inDrive Rentable") { onInputChange(TEST_SAMPLE_INDRIVE_COP) }
                    SampleFillChip("No Rentable") { onInputChange(TEST_SAMPLE_LOW_PROFIT_COP) }
                    SampleFillChip("Incompleta (Gris)") { onInputChange(TEST_SAMPLE_INCOMPLETE_COP) }
                }
            }

            item {
                OutlinedTextField(
                    value = state.inputText,
                    onValueChange = onInputChange,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 165.dp)
                        .testTag("test_offer_input"),
                    label = { Text("Texto crudo de oferta (Uber o inDrive)") },
                    placeholder = {
                        Text(
                            text = "Ej:\ninDrive\nAceptar por $16.500 COP\n3 min (800 m) de ti\n11 min (4,4 km) recorrido",
                            color = TextMuted
                        )
                    },
                    textStyle = TextStyle(
                        fontFamily = MonoFontFamily,
                        fontSize = 13.sp,
                        lineHeight = 19.sp,
                        color = TextPrimary
                    ),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = ElectricAmber,
                        unfocusedBorderColor = CockpitBorder,
                        focusedContainerColor = CockpitSurface,
                        unfocusedContainerColor = CockpitSurface,
                        focusedLabelColor = ElectricAmber,
                        unfocusedLabelColor = TextSecondary
                    ),
                    shape = RoundedCornerShape(14.dp)
                )
            }

            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = onRunParser,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 52.dp)
                                .testTag("run_parser_button"),
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = ElectricAmber,
                                contentColor = ObsidianBackground
                            )
                        ) {
                            Icon(Icons.Filled.PlayArrow, contentDescription = null)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("EVALUAR OFERTA", style = MaterialTheme.typography.labelLarge)
                        }

                        OutlinedButton(
                            onClick = onClear,
                            modifier = Modifier
                                .heightIn(min = 52.dp)
                                .testTag("clear_test_input_button"),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, CockpitBorder),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = TextSecondary)
                        ) {
                            Icon(Icons.Filled.CleaningServices, contentDescription = "Limpiar texto", modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Limpiar", style = MaterialTheme.typography.labelMedium)
                        }
                    }

                    OutlinedButton(
                        onClick = { onRunDualComparison(TEST_SAMPLE_UBER_COP, TEST_SAMPLE_INDRIVE_COP) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("run_dual_comparison_button"),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, IceCyan),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = IceCyan.copy(alpha = 0.10f),
                            contentColor = IceCyan
                        )
                    ) {
                        Icon(Icons.Filled.CompareArrows, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("COMPARAR UBER vs INDRIVE (NETO/MIN)", style = MaterialTheme.typography.labelMedium)
                    }
                }
            }

            state.comparisonPreview?.let { comp ->
                item {
                    MultiPlatformComparisonCard(comparison = comp)
                }
            }

            val parsed = state.parsedResult
            if (parsed != null) {
                item {
                    SectionHeader(title = "RESULTADO INTERPRETADO + RENTABILIDAD")
                    Spacer(modifier = Modifier.height(8.dp))
                    OfferTelemetryCard(
                        offer = parsed,
                        evaluation = state.parsedEvaluation,
                        initiallyExpandRaw = true
                    )
                }

                item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (canShowOverlay && state.parsedEvaluation != null) {
                            Button(
                                onClick = onPreviewInOverlay,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 50.dp)
                                    .testTag("preview_test_overlay_button"),
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = SignalEmerald,
                                    contentColor = ObsidianBackground
                                )
                            ) {
                                Icon(Icons.Filled.PictureInPictureAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "PROBAR OVERLAY (VIGENCIA ${maxOfferAgeSeconds}s)",
                                    style = MaterialTheme.typography.labelLarge
                                )
                            }
                        }

                        OutlinedButton(
                            onClick = onSaveResult,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 50.dp)
                                .testTag("save_test_offer_button"),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, SignalEmerald),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = SignalEmerald.copy(alpha = 0.1f),
                                contentColor = SignalEmerald
                            )
                        ) {
                            Icon(Icons.Filled.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("GUARDAR EN HISTORIAL (COMO PRUEBA)", style = MaterialTheme.typography.labelMedium)
                        }

                        if (!state.lastSavedMessage.isNullOrBlank()) {
                            Text(
                                text = state.lastSavedMessage,
                                style = MaterialTheme.typography.bodySmall,
                                color = SignalEmerald
                            )
                        }
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(12.dp)) }
        }
    }
}

@Composable
private fun SampleFillChip(label: String, onClick: () -> Unit) {
    FilterChip(
        selected = false,
        onClick = onClick,
        label = {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium
            )
        },
        colors = FilterChipDefaults.filterChipColors(
            containerColor = CockpitSurfaceElevated,
            labelColor = IceCyan
        ),
        border = FilterChipDefaults.filterChipBorder(
            enabled = true,
            selected = false,
            borderColor = CockpitBorder
        )
    )
}
