package com.example.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccessibilityNew
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.PictureInPictureAlt
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.filled.ScreenShare
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.model.EventLog
import com.example.model.LogLevel
import com.example.model.ProfitabilityRules
import com.example.model.ReaderRuntimeState
import com.example.ui.MainUiState
import com.example.ui.components.BadgePill
import com.example.ui.components.InDriveLime
import com.example.ui.components.MultiPlatformComparisonCard
import com.example.ui.components.OfferTelemetryCard
import com.example.ui.components.formatTimestamp
import com.example.ui.theme.CockpitBorder
import com.example.ui.theme.CockpitSurface
import com.example.ui.theme.CockpitSurfaceElevated
import com.example.ui.theme.CrimsonAlert
import com.example.ui.theme.CrimsonAlertDark
import com.example.ui.theme.ElectricAmber
import com.example.ui.theme.IceCyan
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.ObsidianBackground
import com.example.ui.theme.SignalEmerald
import com.example.ui.theme.SignalEmeraldDark
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

@Composable
fun ControlScreen(
    uiState: MainUiState,
    onActivateReader: () -> Unit,
    onStopReader: () -> Unit,
    onRequestMediaProjection: () -> Unit,
    onCaptureOcrOnce: () -> Unit,
    onPreviewLatestOverlay: () -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onOpenOverlaySettings: () -> Unit,
    onRequestNotificationPermission: () -> Unit,
    onNavigateToAllLogs: () -> Unit,
    onNavigateToTestMode: () -> Unit,
    modifier: Modifier = Modifier
) {
    val runtime = uiState.runtime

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
            // Cabecera multiplataforma v0.2
            item {
                val rules = uiState.settings.rules
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column {
                        Text(
                            text = stringResource(R.string.app_name),
                            style = MaterialTheme.typography.headlineMedium,
                            color = TextPrimary
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "v0.2 · MULTIPLATAFORMA",
                                style = MaterialTheme.typography.labelSmall,
                                color = ElectricAmber
                            )
                            BadgePill(
                                text = if (rules.uberEnabled) "UBER ON" else "UBER OFF",
                                accent = if (rules.uberEnabled) TextPrimary else TextMuted,
                                filled = false
                            )
                            BadgePill(
                                text = if (rules.inDriveEnabled) "INDRIVE ON" else "INDRIVE OFF",
                                accent = if (rules.inDriveEnabled) InDriveLime else TextMuted,
                                filled = false
                            )
                        }
                    }
                    BadgePill(
                        text = if (runtime.isReaderActive) "EN LÍNEA" else "EN ESPERA",
                        accent = if (runtime.isReaderActive) SignalEmerald else TextMuted,
                        filled = true
                    )
                }
            }

            // 1. Estado del lector
            item {
                ReaderStatusHeroCard(
                    runtime = runtime,
                    rules = uiState.settings.rules
                )
            }

            // 2 & 3. Estado de permisos
            item {
                SectionHeader(title = "PERMISOS DEL SISTEMA")
                Spacer(modifier = Modifier.height(8.dp))
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    PermissionStatusRow(
                        icon = Icons.Filled.AccessibilityNew,
                        title = "Permiso de Accesibilidad",
                        subtitle = when {
                            runtime.isAccessibilityEnabled && runtime.isAccessibilityConnected ->
                                "Conectado para Uber Driver + inDrive (solo lectura)"
                            runtime.isAccessibilityEnabled ->
                                "Habilitado en ajustes · esperando conexión"
                            else ->
                                "Requerido para leer ofertas en Uber Driver e inDrive"
                        },
                        isGranted = runtime.isAccessibilityEnabled,
                        actionLabel = if (runtime.isAccessibilityEnabled) "Ajustes" else stringResource(R.string.action_open_accessibility),
                        testTag = "accessibility_permission_button",
                        onAction = onOpenAccessibilitySettings
                    )

                    PermissionStatusRow(
                        icon = Icons.Filled.ScreenShare,
                        title = "Permiso de Captura (MediaProjection)",
                        subtitle = if (runtime.isMediaProjectionActive) {
                            "Sesión autorizada · OCR bajo demanda (sin grabación continua)"
                        } else {
                            "Autorización explícita necesaria para respaldo OCR con ML Kit"
                        },
                        isGranted = runtime.isMediaProjectionActive,
                        actionLabel = if (runtime.isMediaProjectionActive) "Renovar" else stringResource(R.string.action_request_capture),
                        testTag = "capture_permission_button",
                        onAction = onRequestMediaProjection
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        CompactPermissionChip(
                            icon = Icons.Filled.Layers,
                            label = "Overlay Flotante",
                            isGranted = runtime.isOverlayPermissionGranted,
                            onClick = onOpenOverlaySettings,
                            testTag = "overlay_permission_button",
                            modifier = Modifier.weight(1f)
                        )
                        CompactPermissionChip(
                            icon = Icons.Filled.Notifications,
                            label = "Notificaciones",
                            isGranted = runtime.isNotificationPermissionGranted,
                            onClick = onRequestNotificationPermission,
                            testTag = "notification_permission_button",
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            // 4 & 5. Botones ACTIVAR LECTOR / DETENER LECTOR + OCR único
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = onActivateReader,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 56.dp)
                                .testTag("activate_reader_button"),
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (runtime.isReaderActive) SignalEmerald else ElectricAmber,
                                contentColor = ObsidianBackground
                            )
                        ) {
                            Icon(
                                imageVector = Icons.Filled.PlayArrow,
                                contentDescription = null,
                                modifier = Modifier.size(22.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = stringResource(R.string.action_activate_reader),
                                style = MaterialTheme.typography.labelLarge
                            )
                        }

                        OutlinedButton(
                            onClick = onStopReader,
                            enabled = runtime.isReaderActive || runtime.isMediaProjectionActive,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 56.dp)
                                .testTag("stop_reader_button"),
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(
                                width = 1.5.dp,
                                color = if (runtime.isReaderActive || runtime.isMediaProjectionActive) {
                                    CrimsonAlert
                                } else {
                                    CockpitBorder
                                }
                            ),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = if (runtime.isReaderActive) CrimsonAlertDark else Color.Transparent,
                                contentColor = CrimsonAlert,
                                disabledContentColor = TextMuted
                            )
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Stop,
                                contentDescription = null,
                                modifier = Modifier.size(22.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = stringResource(R.string.action_stop_reader),
                                style = MaterialTheme.typography.labelLarge
                            )
                        }
                    }

                    if (runtime.isMediaProjectionActive) {
                        OutlinedButton(
                            onClick = onCaptureOcrOnce,
                            enabled = !runtime.isOcrProcessing,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 50.dp)
                                .testTag("capture_ocr_once_button"),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, IceCyan),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = IceCyan.copy(alpha = 0.12f),
                                contentColor = IceCyan
                            )
                        ) {
                            if (runtime.isOcrProcessing) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = IceCyan
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Text("PROCESANDO ML KIT OCR...", style = MaterialTheme.typography.labelLarge)
                            } else {
                                Icon(
                                    imageVector = Icons.Filled.CameraAlt,
                                    contentDescription = null,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = stringResource(R.string.action_capture_ocr_once),
                                    style = MaterialTheme.typography.labelLarge
                                )
                            }
                        }
                    }
                }
            }

            // Comparativa en tiempo real Uber vs inDrive (si hay ofertas recientes de ambas apps)
            uiState.recentComparison?.let { comparison ->
                item {
                    MultiPlatformComparisonCard(comparison = comparison)
                }
            }

            // 6. Última oferta detectada + evaluación de rentabilidad
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    SectionHeader(title = "ÚLTIMA OFERTA DETECTADA")
                    if (uiState.latestEvaluation != null && runtime.isOverlayPermissionGranted) {
                        TextButton(
                            onClick = onPreviewLatestOverlay,
                            modifier = Modifier.testTag("preview_latest_overlay_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.PictureInPictureAlt,
                                contentDescription = null,
                                tint = ElectricAmber,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "Probar Overlay",
                                color = ElectricAmber,
                                style = MaterialTheme.typography.labelMedium
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
                val latest = uiState.latestOffer
                if (latest != null) {
                    OfferTelemetryCard(
                        offer = latest,
                        evaluation = uiState.latestEvaluation
                    )
                } else {
                    EmptyOfferCard(onOpenTestMode = onNavigateToTestMode)
                }
            }

            // 7. Registro de eventos
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    SectionHeader(title = "REGISTRO DE EVENTOS")
                    TextButton(
                        onClick = onNavigateToAllLogs,
                        modifier = Modifier.testTag("view_all_logs_button")
                    ) {
                        Text(
                            text = "Ver completo (${uiState.eventLogs.size})",
                            color = IceCyan,
                            style = MaterialTheme.typography.labelMedium
                        )
                    }
                }
            }

            if (uiState.eventLogs.isEmpty()) {
                item {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        color = CockpitSurface,
                        border = BorderStroke(1.dp, CockpitBorder)
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Terminal,
                                contentDescription = null,
                                tint = TextMuted
                            )
                            Text(
                                text = "Aún no hay eventos registrados. Activa el lector o prueba Uber/inDrive en Modo Prueba.",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary
                            )
                        }
                    }
                }
            } else {
                items(
                    items = uiState.eventLogs.take(6),
                    key = { it.id }
                ) { log ->
                    CompactEventLogRow(log = log)
                }
            }

            item { Spacer(modifier = Modifier.height(12.dp)) }
        }
    }
}

@Composable
private fun ReaderStatusHeroCard(
    runtime: ReaderRuntimeState,
    rules: ProfitabilityRules
) {
    val activeAccent by animateColorAsState(
        targetValue = if (runtime.isReaderActive) SignalEmerald else CrimsonAlert,
        label = "reader_status_accent"
    )
    val bgBrush = if (runtime.isReaderActive) {
        Brush.linearGradient(listOf(SignalEmeraldDark, CockpitSurface))
    } else {
        Brush.linearGradient(listOf(CockpitSurfaceElevated, CockpitSurface))
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(bgBrush)
            .border(1.5.dp, activeAccent.copy(alpha = 0.6f), RoundedCornerShape(18.dp))
            .padding(16.dp)
            .testTag("reader_status_card")
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(12.dp)
                            .clip(CircleShape)
                            .background(activeAccent)
                    )
                    Text(
                        text = if (runtime.isReaderActive) {
                            stringResource(R.string.status_reader_active)
                        } else {
                            stringResource(R.string.status_reader_stopped)
                        },
                        style = MaterialTheme.typography.titleLarge,
                        color = if (runtime.isReaderActive) SignalEmerald else TextPrimary
                    )
                }
                Icon(
                    imageVector = Icons.Filled.Radar,
                    contentDescription = stringResource(R.string.cd_reader_status_icon),
                    tint = activeAccent,
                    modifier = Modifier.size(26.dp)
                )
            }

            val modeSummary = buildString {
                if (!runtime.isReaderActive) {
                    append("El servicio está detenido. Perfil activo: ${rules.vehicleName} (costo $${rules.operatingCostPerKm.toInt()}/km). Ninguna lectura ni overlay está en ejecución.")
                } else {
                    append("Monitoreando en modo solo lectura (< 3 s cálculo) · ${rules.vehicleName}. ")
                    if (runtime.isOverlayPermissionGranted) {
                        if (rules.overlayPersistentWhileActive) {
                            append("Overlay visible mientras la oferta esté vigente (${rules.maxOfferAgeSeconds}s).")
                        } else {
                            append("Overlay con auto-ocultamiento opcional (${rules.overlayAutoHideSeconds}s).")
                        }
                    } else {
                        append("Concede permiso de Overlay Flotante para alertas sobre pantalla.")
                    }
                }
            }
            Text(
                text = modeSummary,
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "Última lectura: ${runtime.lastReadTimestampMillis?.let { formatTimestamp(it) } ?: "—"}",
                    fontFamily = MonoFontFamily,
                    fontSize = 11.sp,
                    color = TextMuted
                )
                if (runtime.isOverlayVisible) {
                    Text(
                        text = "· Alerta HUD activa",
                        fontFamily = MonoFontFamily,
                        fontSize = 11.sp,
                        color = ElectricAmber
                    )
                }
            }

            if (!runtime.lastErrorMessage.isNullOrBlank()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(CrimsonAlertDark)
                        .border(1.dp, CrimsonAlert.copy(alpha = 0.5f), RoundedCornerShape(10.dp))
                        .padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.ErrorOutline,
                        contentDescription = null,
                        tint = CrimsonAlert,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = runtime.lastErrorMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = TextPrimary
                    )
                }
            }
        }
    }
}

@Composable
private fun PermissionStatusRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    isGranted: Boolean,
    actionLabel: String,
    testTag: String,
    onAction: () -> Unit
) {
    val accent = if (isGranted) SignalEmerald else ElectricAmber
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = CockpitSurface,
        border = BorderStroke(1.dp, if (isGranted) SignalEmerald.copy(alpha = 0.4f) else CockpitBorder)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(accent.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = stringResource(R.string.cd_permission_icon),
                    tint = accent,
                    modifier = Modifier.size(22.dp)
                )
            }

            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    Icon(
                        imageVector = if (isGranted) Icons.Filled.CheckCircle else Icons.Filled.WarningAmber,
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(15.dp)
                    )
                }
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )
            }

            OutlinedButton(
                onClick = onAction,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag(testTag),
                shape = RoundedCornerShape(10.dp),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                border = BorderStroke(1.dp, accent.copy(alpha = 0.7f)),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = accent)
            ) {
                Text(
                    text = actionLabel,
                    style = MaterialTheme.typography.labelMedium
                )
            }
        }
    }
}

@Composable
private fun CompactPermissionChip(
    icon: ImageVector,
    label: String,
    isGranted: Boolean,
    onClick: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier
) {
    val accent = if (isGranted) SignalEmerald else TextSecondary
    Surface(
        onClick = onClick,
        modifier = modifier
            .heightIn(min = 48.dp)
            .testTag(testTag),
        shape = RoundedCornerShape(12.dp),
        color = CockpitSurface,
        border = BorderStroke(1.dp, if (isGranted) SignalEmerald.copy(alpha = 0.4f) else CockpitBorder)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = accent,
                modifier = Modifier.size(18.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = if (isGranted) "CONCEDIDO" else "CONFIGURAR",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (isGranted) SignalEmerald else ElectricAmber
                )
            }
        }
    }
}

@Composable
private fun EmptyOfferCard(onOpenTestMode: () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = CockpitSurface,
        border = BorderStroke(1.dp, CockpitBorder)
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "Sin ofertas capturadas todavía",
                style = MaterialTheme.typography.titleMedium,
                color = TextPrimary
            )
            Text(
                text = "La lectura real sobre Uber Driver e inDrive debe verificarse en dispositivo físico con los permisos activos. Puedes validar el parser, las reglas y la comparativa en Modo Prueba.",
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary
            )
            OutlinedButton(
                onClick = onOpenTestMode,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("empty_open_test_mode_button"),
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, ElectricAmber),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = ElectricAmber)
            ) {
                Text("IR A MODO DE PRUEBA", style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}

@Composable
fun SectionHeader(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.labelMedium,
        color = TextMuted
    )
}

@Composable
fun CompactEventLogRow(log: EventLog) {
    val color = when (log.level) {
        LogLevel.OFFER -> SignalEmerald
        LogLevel.INFO -> IceCyan
        LogLevel.WARN -> ElectricAmber
        LogLevel.ERROR -> CrimsonAlert
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(10.dp),
        color = CockpitSurface,
        border = BorderStroke(1.dp, CockpitBorder)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    BadgePill(text = log.level.labelEs, accent = color, filled = true)
                    Text(
                        text = log.component.labelEs.uppercase(),
                        style = MaterialTheme.typography.labelSmall,
                        color = TextSecondary
                    )
                }
                Text(
                    text = formatTimestamp(log.timestampMillis),
                    fontFamily = MonoFontFamily,
                    fontSize = 10.sp,
                    color = TextMuted
                )
            }
            Text(
                text = log.message,
                style = MaterialTheme.typography.bodySmall,
                color = TextPrimary
            )
            if (!log.details.isNullOrBlank()) {
                Text(
                    text = log.details,
                    fontFamily = MonoFontFamily,
                    fontSize = 11.sp,
                    color = TextMuted,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
