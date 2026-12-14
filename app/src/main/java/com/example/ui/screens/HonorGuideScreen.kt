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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.SettingsApplications
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.compat.HonorDiagnosticReport
import com.example.compat.InstalledPlatformCheck
import com.example.model.ReaderSettings
import com.example.ui.components.BadgePill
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

@Composable
fun HonorGuideScreen(
    settings: ReaderSettings,
    diagnostic: HonorDiagnosticReport?,
    onRefreshDiagnostic: () -> Unit,
    onOpenAppDetails: () -> Unit,
    onOpenBatterySettings: () -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onOpenOverlaySettings: () -> Unit,
    onDebounceChange: (Long) -> Unit,
    onAutoOcrChange: (Boolean) -> Unit,
    onOverlayToggle: (Boolean) -> Unit,
    onIncludeRawLogsToggle: (Boolean) -> Unit,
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
                        text = "HONOR MagicOS 8 · Diagnóstico",
                        style = MaterialTheme.typography.headlineSmall,
                        color = TextPrimary
                    )
                    Text(
                        text = "Verificación real en dispositivo (permisos, batería y paquetes instalados) más ajustes locales y guía física.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                }
            }

            // Diagnóstico en tiempo real (HonorCompatibilityManager)
            if (diagnostic != null) {
                item {
                    GuideCard(
                        icon = Icons.Filled.PhoneAndroid,
                        accent = ElectricAmber,
                        title = "DIAGNÓSTICO REAL DEL DISPOSITIVO",
                        trailingAction = {
                            TextButton(
                                onClick = onRefreshDiagnostic,
                                modifier = Modifier.testTag("refresh_honor_diagnostic_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Refresh,
                                    contentDescription = "Re-evaluar diagnóstico",
                                    tint = IceCyan,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Re-evaluar", color = IceCyan, style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "${diagnostic.manufacturer} ${diagnostic.model}",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = TextPrimary
                                )
                                Text(
                                    text = "Android ${diagnostic.androidRelease} (SDK ${diagnostic.sdkInt})" +
                                        (diagnostic.magicOsVersion?.let { " · MagicOS/EMUI: $it" } ?: ""),
                                    fontFamily = MonoFontFamily,
                                    fontSize = 11.sp,
                                    color = TextMuted
                                )
                            }
                            BadgePill(
                                text = if (diagnostic.isHonorDevice) "HONOR" else "ANDROID",
                                accent = if (diagnostic.isHonorDevice) SignalEmerald else IceCyan,
                                filled = true
                            )
                        }

                        HorizontalDivider(color = CockpitBorder)

                        DiagnosticCheckRow("Accesibilidad", diagnostic.isAccessibilityEnabled)
                        DiagnosticCheckRow("Superposición (Overlay)", diagnostic.isOverlayPermissionGranted)
                        DiagnosticCheckRow("MediaProjection (OCR)", diagnostic.isMediaProjectionActive)
                        DiagnosticCheckRow("Notificaciones FGS", diagnostic.isNotificationPermissionGranted)
                        DiagnosticCheckRow("Sin optimización de batería", diagnostic.isBatteryOptimizationIgnored)

                        HorizontalDivider(color = CockpitBorder)

                        Text(
                            text = "VERIFICACIÓN DE PAQUETES DE REFERENCIA",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextMuted
                        )
                        PackageCheckRow(diagnostic.uberPackageCheck)
                        PackageCheckRow(diagnostic.inDrivePackageCheck)

                        HorizontalDivider(color = CockpitBorder)

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = onOpenAppDetails,
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("open_app_details_button"),
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, ElectricAmber.copy(alpha = 0.6f))
                            ) {
                                Icon(Icons.Filled.SettingsApplications, contentDescription = null, tint = ElectricAmber, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Info / Restringidos", color = ElectricAmber, style = MaterialTheme.typography.labelSmall)
                            }
                            OutlinedButton(
                                onClick = onOpenBatterySettings,
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("open_battery_settings_button"),
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, IceCyan.copy(alpha = 0.6f))
                            ) {
                                Icon(Icons.Filled.BatteryChargingFull, contentDescription = null, tint = IceCyan, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Batería", color = IceCyan, style = MaterialTheme.typography.labelSmall)
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = onOpenAccessibilitySettings,
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("guide_open_accessibility_button"),
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, CockpitBorder)
                            ) {
                                Text("Accesibilidad", color = TextPrimary, style = MaterialTheme.typography.labelSmall)
                            }
                            OutlinedButton(
                                onClick = onOpenOverlaySettings,
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("guide_open_overlay_button"),
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, CockpitBorder)
                            ) {
                                Text("Superposición", color = TextPrimary, style = MaterialTheme.typography.labelSmall)
                            }
                        }

                        if (diagnostic.recommendations.isNotEmpty()) {
                            HorizontalDivider(color = CockpitBorder)
                            diagnostic.recommendations.forEach { rec ->
                                Text(
                                    text = "• $rec",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextSecondary
                                )
                            }
                        }
                    }
                }
            }

            // Ajustes locales DataStore
            item {
                GuideCard(
                    icon = Icons.Filled.Build,
                    accent = IceCyan,
                    title = "AJUSTES LOCALES DEL LECTOR (DATASTORE)"
                ) {
                    SettingSwitchRow(
                        title = "OCR de respaldo automático",
                        subtitle = "Ejecuta una única captura OCR cuando Uber Driver o inDrive muestran una oferta con datos incompletos.",
                        checked = settings.autoOcrFallbackEnabled,
                        onCheckedChange = onAutoOcrChange,
                        testTag = "switch_auto_ocr"
                    )
                    HorizontalDivider(color = CockpitBorder)
                    SettingSwitchRow(
                        title = "Ventana flotante inteligente (Overlay)",
                        subtitle = "Muestra la tarjeta de rentabilidad y semáforo sobre Uber Driver e inDrive mientras la oferta esté vigente.",
                        checked = settings.overlayEnabled,
                        onCheckedChange = onOverlayToggle,
                        testTag = "switch_overlay"
                    )
                    HorizontalDivider(color = CockpitBorder)
                    SettingSwitchRow(
                        title = "Guardar texto crudo en registro de eventos",
                        subtitle = "Útil para auditar en campo qué nodos accesibles devuelven Uber Driver e inDrive.",
                        checked = settings.includeRawDumpInLogs,
                        onCheckedChange = onIncludeRawLogsToggle,
                        testTag = "switch_raw_logs"
                    )
                    HorizontalDivider(color = CockpitBorder)
                    Column(modifier = Modifier.padding(top = 6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Enfriamiento anti-duplicados",
                                style = MaterialTheme.typography.titleSmall,
                                color = TextPrimary
                            )
                            Text(
                                text = "${settings.debounceMillis / 1000.0} s",
                                fontFamily = MonoFontFamily,
                                color = ElectricAmber
                            )
                        }
                        Slider(
                            value = settings.debounceMillis.toFloat(),
                            onValueChange = { onDebounceChange(it.toLong()) },
                            valueRange = 1500f..10000f,
                            steps = 16,
                            colors = SliderDefaults.colors(
                                thumbColor = ElectricAmber,
                                activeTrackColor = ElectricAmber
                            )
                        )
                    }
                }
            }

            // Pasos HONOR MagicOS 8
            item {
                GuideCard(
                    icon = Icons.Filled.Build,
                    accent = ElectricAmber,
                    title = "INSTALACIÓN Y PRUEBA EN HONOR (MAGICOS 8 / ANDROID 14)"
                ) {
                    val steps = listOf(
                        "1. Instalación APK (sideload): habilita 'Instalar aplicaciones desconocidas' para el navegador o gestor de archivos e instala el APK.",
                        "2. Desbloquear Ajustes Restringidos (Android 14): pulsa 'Info / Restringidos' arriba > menú (⋮ arriba derecha) > 'Permitir ajustes restringidos'.",
                        "3. Activar Accesibilidad: Ajustes > Funciones de accesibilidad > Accesibilidad > Servicios instalados > Copiloto Conductor · Uber + inDrive > Activar.",
                        "4. Evitar cierre agresivo de MagicOS 8: Ajustes > Batería > Inicio de aplicaciones > Copiloto Conductor > desactiva 'Gestionar automáticamente' y habilita las 3 opciones manuales (Inicio automático, Inicio secundario y Ejecutar en segundo plano). Fija el candado en Recientes.",
                        "5. Permiso de Superposición (Overlay): concede 'Mostrar sobre otras aplicaciones'. El overlay permanece visible mientras la oferta esté vigente (sin ocultarse forzosamente a los 3 s), se marca VENCIDA al expirar y permite minimizar, mover o cerrar.",
                        "6. Prueba multiplataforma real: verifica arriba si los paquetes com.ubercab.driver y sinet.startup.inDriver figuran instalados, ajusta las reglas de Chevrolet Tracker en 'Reglas', activa el lector en 'Control' y prueba ofertas reales."
                    )
                    steps.forEach { step ->
                        Text(
                            text = step,
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                    }
                }
            }

            // Limitaciones explícitas de compatibilidad
            item {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    color = CrimsonAlertDark,
                    border = BorderStroke(1.dp, CrimsonAlert.copy(alpha = 0.6f))
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Filled.WarningAmber, contentDescription = null, tint = CrimsonAlert)
                            Text(
                                text = "LIMITACIONES DE COMPATIBILIDAD DECLARADAS",
                                style = MaterialTheme.typography.labelMedium,
                                color = CrimsonAlert
                            )
                        }
                        val limits = listOf(
                            "• Validación pendiente en dispositivo físico HONOR MagicOS 8: la lectura en campo sobre Uber Driver e inDrive NO se declara funcional hasta probarla en hardware real.",
                            "• Paquetes de referencia: com.ubercab.driver y sinet.startup.inDriver se verifican dinámicamente con PackageManager; variantes regionales pueden usar otro ID.",
                            "• Android 14 / MagicOS 8 MediaProjection: el permiso de captura es de un solo uso por sesión; elige siempre 'Toda la pantalla' para respaldo OCR multiapp.",
                            "• Vistas protegidas (FLAG_SECURE): si Uber o inDrive activan FLAG_SECURE, MediaProjection devolverá fotogramas negros y el OCR no podrá leer texto.",
                            "• Gestión energética de MagicOS: sin excluir la app de la gestión automática de batería, el sistema puede detener AccessibilityService en segundo plano."
                        )
                        limits.forEach { itemText ->
                            Text(
                                text = itemText,
                                style = MaterialTheme.typography.bodySmall,
                                color = TextPrimary
                            )
                        }
                    }
                }
            }

            // Garantías de seguridad
            item {
                GuideCard(
                    icon = Icons.Filled.Security,
                    accent = SignalEmerald,
                    title = "GARANTÍAS DE SEGURIDAD Y PRIVACIDAD"
                ) {
                    val rules = listOf(
                        "• Sin permiso INTERNET en AndroidManifest.xml: ningún dato puede enviarse a servidores externos.",
                        "• canPerformGestures = false: AccessibilityReader es de solo lectura; jamás pulsa aceptar, rechazar ni contraofertar.",
                        "• Sin captura continua ni almacenamiento de imágenes: MediaProjection procesa un fotograma puntual en RAM con ML Kit y libera el bitmap de inmediato.",
                        "• Captura transparente: notificación persistente de servicio en primer plano e indicador nativo de Android."
                    )
                    rules.forEach { rule ->
                        Text(
                            text = rule,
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
private fun DiagnosticCheckRow(label: String, ok: Boolean) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(text = label, style = MaterialTheme.typography.bodySmall, color = TextPrimary)
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                imageVector = if (ok) Icons.Filled.CheckCircle else Icons.Filled.WarningAmber,
                contentDescription = null,
                tint = if (ok) SignalEmerald else ElectricAmber,
                modifier = Modifier.size(14.dp)
            )
            Text(
                text = if (ok) "OK" else "PENDIENTE",
                fontFamily = MonoFontFamily,
                fontSize = 11.sp,
                color = if (ok) SignalEmerald else ElectricAmber
            )
        }
    }
}

@Composable
private fun PackageCheckRow(check: InstalledPlatformCheck) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = check.platformName, style = MaterialTheme.typography.bodySmall, color = TextPrimary)
            Text(
                text = check.referencePackage,
                fontFamily = MonoFontFamily,
                fontSize = 10.sp,
                color = TextMuted
            )
        }
        Text(
            text = if (check.isInstalled) {
                "INSTALADO ${check.installedVersionName?.let { "v$it" }.orEmpty()}".trim()
            } else {
                "NO DETECTADO"
            },
            fontFamily = MonoFontFamily,
            fontSize = 11.sp,
            color = if (check.isInstalled) SignalEmerald else ElectricAmber
        )
    }
}

@Composable
private fun GuideCard(
    icon: ImageVector,
    accent: Color,
    title: String,
    trailingAction: (@Composable () -> Unit)? = null,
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
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = title,
                        style = MaterialTheme.typography.labelMedium,
                        color = accent
                    )
                }
                trailingAction?.invoke()
            }
            content()
        }
    }
}

@Composable
private fun SettingSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = TextPrimary
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = TextMuted
            )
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
