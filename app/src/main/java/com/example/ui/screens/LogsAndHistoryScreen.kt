package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.EventLog
import com.example.model.LogLevel
import com.example.model.OfferData
import com.example.ui.components.OfferTelemetryCard
import com.example.ui.components.formatTimestamp
import com.example.ui.theme.CockpitBorder
import com.example.ui.theme.CockpitSurface
import com.example.ui.theme.CockpitSurfaceElevated
import com.example.ui.theme.CrimsonAlert
import com.example.ui.theme.ElectricAmber
import com.example.ui.theme.IceCyan
import com.example.ui.theme.ObsidianBackground
import com.example.ui.theme.SignalEmerald
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

@Composable
fun LogsAndHistoryScreen(
    offers: List<OfferData>,
    offerEvaluations: Map<Long, com.example.profitability.ProfitabilityEvaluation>,
    logs: List<EventLog>,
    selectedLogFilter: LogLevel?,
    onSelectLogFilter: (LogLevel?) -> Unit,
    onDeleteOffer: (Long) -> Unit,
    onClearOffers: () -> Unit,
    onClearLogs: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    var copiedNotice by remember { mutableStateOf(false) }

    val filteredLogs = remember(logs, selectedLogFilter) {
        if (selectedLogFilter == null) logs else logs.filter { it.level == selectedLogFilter }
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
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Registros Locales",
                        style = MaterialTheme.typography.headlineSmall,
                        color = TextPrimary
                    )
                    Row {
                        if (selectedTab == 0 && filteredLogs.isNotEmpty()) {
                            IconButton(
                                onClick = {
                                    copyLogsToClipboard(context, filteredLogs)
                                    copiedNotice = true
                                },
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("copy_logs_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.ContentCopy,
                                    contentDescription = stringResource(R.string.cd_copy_logs),
                                    tint = IceCyan
                                )
                            }
                        }
                        IconButton(
                            onClick = {
                                if (selectedTab == 0) onClearLogs() else onClearOffers()
                            },
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("clear_current_tab_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.DeleteSweep,
                                contentDescription = stringResource(R.string.cd_clear_logs),
                                tint = CrimsonAlert
                            )
                        }
                    }
                }
            }

            item {
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    SegmentedButton(
                        selected = selectedTab == 0,
                        onClick = {
                            selectedTab = 0
                            copiedNotice = false
                        },
                        shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                        colors = SegmentedButtonDefaults.colors(
                            activeContainerColor = ElectricAmber,
                            activeContentColor = ObsidianBackground,
                            inactiveContainerColor = CockpitSurface,
                            inactiveContentColor = TextSecondary
                        )
                    ) {
                        Text("Eventos y Errores (${logs.size})")
                    }
                    SegmentedButton(
                        selected = selectedTab == 1,
                        onClick = {
                            selectedTab = 1
                            copiedNotice = false
                        },
                        shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                        colors = SegmentedButtonDefaults.colors(
                            activeContainerColor = ElectricAmber,
                            activeContentColor = ObsidianBackground,
                            inactiveContainerColor = CockpitSurface,
                            inactiveContentColor = TextSecondary
                        )
                    ) {
                        Text("Ofertas (${offers.size})")
                    }
                }
            }

            if (copiedNotice) {
                item {
                    Text(
                        text = "Registro copiado al portapapeles en formato texto plano.",
                        style = MaterialTheme.typography.bodySmall,
                        color = SignalEmerald
                    )
                }
            }

            if (selectedTab == 0) {
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        LogFilterChip(
                            label = "Todos",
                            selected = selectedLogFilter == null,
                            onClick = { onSelectLogFilter(null) }
                        )
                        LogLevel.entries.forEach { level ->
                            LogFilterChip(
                                label = level.labelEs,
                                selected = selectedLogFilter == level,
                                onClick = { onSelectLogFilter(level) }
                            )
                        }
                    }
                }

                if (filteredLogs.isEmpty()) {
                    item {
                        EmptyListNotice("Sin eventos registrados para este filtro.")
                    }
                } else {
                    items(filteredLogs, key = { it.id }) { log ->
                        CompactEventLogRow(log = log)
                    }
                }
            } else {
                if (offers.isEmpty()) {
                    item {
                        EmptyListNotice("No hay ofertas guardadas en SQLite todavía.")
                    }
                } else {
                    items(offers, key = { it.id }) { offer ->
                        OfferTelemetryCard(
                            offer = offer,
                            evaluation = offerEvaluations[offer.id],
                            onDelete = { onDeleteOffer(offer.id) }
                        )
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(12.dp)) }
        }
    }
}

@Composable
private fun LogFilterChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(label, style = MaterialTheme.typography.labelMedium) },
        colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = ElectricAmber.copy(alpha = 0.2f),
            selectedLabelColor = ElectricAmber,
            containerColor = CockpitSurfaceElevated,
            labelColor = TextSecondary
        ),
        border = FilterChipDefaults.filterChipBorder(
            enabled = true,
            selected = selected,
            borderColor = CockpitBorder,
            selectedBorderColor = ElectricAmber
        )
    )
}

@Composable
private fun EmptyListNotice(message: String) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = CockpitSurface,
        border = BorderStroke(1.dp, CockpitBorder)
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = TextMuted,
            modifier = Modifier.padding(16.dp)
        )
    }
}

private fun copyLogsToClipboard(context: Context, logs: List<EventLog>) {
    val text = buildString {
        appendLine("=== Copiloto Conductor v0.1 · Registro de Diagnóstico ===")
        logs.forEach { log ->
            append("[${formatTimestamp(log.timestampMillis)}] ")
            append("[${log.level.labelEs}] [${log.component.labelEs}] ")
            appendLine(log.message)
            if (!log.details.isNullOrBlank()) {
                appendLine("  Detalle: ${log.details}")
            }
        }
    }
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    cm.setPrimaryClip(ClipData.newPlainText("copiloto_logs", text))
}
