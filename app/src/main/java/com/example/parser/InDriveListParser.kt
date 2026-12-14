package com.example.parser

import com.example.model.CaptureSource
import com.example.model.ConfidenceLevel
import com.example.model.OfferCompleteness
import com.example.model.OfferData
import com.example.model.OfferStatus
import java.util.Locale

enum class InDriveScreenMode {
    LIST,
    DETAIL
}

/**
 * Representación pura de un nodo con texto y geometría de pantalla para segmentar filas
 * sin depender de clases de Android (permite pruebas unitarias JVM deterministas).
 */
data class ScreenTextNode(
    val text: String,
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int,
    val order: Int,
    val containerRowId: Int? = null
)

data class InDriveParseResult(
    val screenMode: InDriveScreenMode,
    val offers: List<OfferData>
)

/**
 * Segmentador por filas y parser especializado para la lista de solicitudes de inDrive
 * y su pantalla de detalle individual.
 *
 * Regla clave de inDrive en Colombia:
 * - En la pantalla de LISTA cada fila muestra únicamente la distancia aproximada hacia el pasajero
 *   ("~2,2 km" = recogida), el precio ("COL$8,000"), dirección, calificación y antigüedad ("48 seg.", "1 min").
 * - La distancia del viaje y su duración NO son visibles hasta abrir el detalle de una solicitud.
 * - Por ello, en modo LISTA se deja tripDistanceKm = null y los tiempos de viaje = null,
 *   nunca mezclando datos entre filas ni inventando campos.
 */
class InDriveListParser(
    private val detailOfferParser: InDriveOfferParser = InDriveOfferParser()
) {

    /**
     * Segmenta una lista de nodos de accesibilidad con coordenadas en bloques de texto independientes por fila.
     * Prioriza la agrupación por contenedor padre repetido (RecyclerView/LazyColumn) cuando está presente;
     * de lo contrario agrupa por posición vertical y marcadores de inicio de fila ("~x km" o nueva tarifa).
     */
    fun segmentNodesIntoRows(nodes: List<ScreenTextNode>): List<String> {
        val cleanedNodes = nodes
            .map { it.copy(text = it.text.replace('\u00A0', ' ').replace(Regex("\\s+"), " ").trim()) }
            .filter { it.text.isNotBlank() }

        if (cleanedNodes.isEmpty()) return emptyList()

        // 1. Si el árbol ya identificó contenedores de fila repetidos (ej. hijos de RecyclerView), respetarlos estrictamente
        val groupedByContainer = cleanedNodes.filter { it.containerRowId != null }
            .groupBy { it.containerRowId!! }
        if (groupedByContainer.size >= 2) {
            return groupedByContainer.values
                .map { rowNodes ->
                    rowNodes.sortedWith(compareBy<ScreenTextNode>({ it.top }, { it.left }, { it.order }))
                }
                .sortedBy { it.first().top }
                .mapNotNull { rowNodes ->
                    val lines = deduplicateAdjacentLines(rowNodes.map { it.text })
                    lines.joinToString("\n").takeIf { it.isNotBlank() }
                }
        }

        // 2. Agrupación por posición vertical + inicio de fila ("~x,x km" o nuevo precio si la fila ya tiene precio)
        val ordered = cleanedNodes.sortedWith(compareBy<ScreenTextNode>({ it.top }, { it.left }, { it.order }))
        val heights = ordered.mapNotNull { n -> (n.bottom - n.top).takeIf { it > 0 } }
        val medianNodeHeight = if (heights.isNotEmpty()) {
            val sortedH = heights.sorted()
            sortedH[sortedH.size / 2]
        } else {
            48
        }
        val rowGapThresholdPx = (medianNodeHeight * 2.2).toInt().coerceAtLeast(80)

        val rows = mutableListOf<MutableList<ScreenTextNode>>()
        var currentRow = mutableListOf<ScreenTextNode>()
        var currentRowHasFare = false
        var currentRowHasApproxDistance = false
        var currentRowMaxBottom = Int.MIN_VALUE

        for (node in ordered) {
            val isApproxDistance = ParsingPrimitives.APPROX_DISTANCE_LINE_REGEX.containsMatchIn(node.text)
            val hasMoney = ParsingPrimitives.extractMoneyCandidates(listOf(node.text)).isNotEmpty()
            val verticalGap = if (currentRowMaxBottom != Int.MIN_VALUE) node.top - currentRowMaxBottom else 0

            val startsNewRow = currentRow.isNotEmpty() && (
                (isApproxDistance && (currentRowHasApproxDistance || currentRowHasFare)) ||
                    (hasMoney && currentRowHasFare) ||
                    (verticalGap > rowGapThresholdPx && (currentRowHasFare || currentRowHasApproxDistance))
                )

            if (startsNewRow) {
                rows += currentRow
                currentRow = mutableListOf()
                currentRowHasFare = false
                currentRowHasApproxDistance = false
                currentRowMaxBottom = Int.MIN_VALUE
            }

            currentRow += node
            if (isApproxDistance) currentRowHasApproxDistance = true
            if (hasMoney) currentRowHasFare = true
            if (node.bottom > currentRowMaxBottom) {
                currentRowMaxBottom = node.bottom
            }
        }

        if (currentRow.isNotEmpty()) {
            rows += currentRow
        }

        return rows.mapNotNull { rowNodes ->
            val lines = deduplicateAdjacentLines(rowNodes.map { it.text })
            lines.joinToString("\n").takeIf { it.isNotBlank() }
        }
    }

    /**
     * Segmenta texto plano (por ejemplo de OCR o Modo Prueba) en filas independientes de lista inDrive
     * usando patrones de inicio de fila ("~2,2 km" y precios cuando la fila actual ya posee precio).
     */
    fun segmentPlainTextIntoRows(rawText: String): List<String> {
        val lines = ParsingPrimitives.normalizeLines(rawText)
        if (lines.isEmpty()) return emptyList()

        val rows = mutableListOf<MutableList<String>>()
        var currentRow = mutableListOf<String>()
        var currentRowHasFare = false
        var currentRowHasApproxDistance = false

        for (line in lines) {
            val isApproxDistance = ParsingPrimitives.APPROX_DISTANCE_LINE_REGEX.containsMatchIn(line)
            val moneyInLine = ParsingPrimitives.extractMoneyCandidates(listOf(line))
            val hasSingleFare = moneyInLine.size == 1 && !moneyInLine.first().isCounterOffer

            val startsNewRow = currentRow.isNotEmpty() && (
                (isApproxDistance && (currentRowHasApproxDistance || currentRowHasFare)) ||
                    (hasSingleFare && currentRowHasFare)
                )

            if (startsNewRow) {
                rows += currentRow
                currentRow = mutableListOf()
                currentRowHasFare = false
                currentRowHasApproxDistance = false
            }

            currentRow += line
            if (isApproxDistance) currentRowHasApproxDistance = true
            if (hasSingleFare) currentRowHasFare = true
        }

        if (currentRow.isNotEmpty()) {
            rows += currentRow
        }

        return rows
            .map { it.joinToString("\n").trim() }
            .filter { rowText ->
                val hasFare = ParsingPrimitives.extractMoneyCandidates(ParsingPrimitives.normalizeLines(rowText)).isNotEmpty()
                hasFare
            }
    }

    /**
     * Analiza filas ya segmentadas (desde AccessibilityReader) y decide automáticamente si se trata
     * de la pantalla de LISTA de inDrive o de una solicitud abierta en DETALLE.
     */
    fun parseSegmentedRows(
        rowBlocks: List<String>,
        source: CaptureSource,
        timestampMillis: Long = System.currentTimeMillis()
    ): InDriveParseResult {
        val nonBlankRows = rowBlocks.map { it.trim() }.filter { it.isNotBlank() }
        if (nonBlankRows.isEmpty()) {
            return InDriveParseResult(InDriveScreenMode.DETAIL, emptyList())
        }

        val combinedText = nonBlankRows.joinToString("\n")
        val mode = detectScreenMode(nonBlankRows, combinedText)

        if (mode == InDriveScreenMode.DETAIL) {
            val detailOffer = detailOfferParser.parse(combinedText, source, timestampMillis)
            return InDriveParseResult(InDriveScreenMode.DETAIL, listOf(detailOffer))
        }

        val offers = nonBlankRows.mapNotNull { rowText ->
            parseSingleListRow(rowText, source, timestampMillis)
        }
        return InDriveParseResult(InDriveScreenMode.LIST, offers)
    }

    /**
     * Analiza texto completo de inDrive (desde OCR o Modo Prueba), detectando automáticamente
     * si corresponde a la LISTA de varias solicitudes o al DETALLE de una solicitud individual.
     */
    fun parseScreenText(
        rawText: String,
        source: CaptureSource,
        timestampMillis: Long = System.currentTimeMillis()
    ): InDriveParseResult {
        val trimmed = rawText.trim()
        if (trimmed.isBlank()) {
            return InDriveParseResult(InDriveScreenMode.DETAIL, emptyList())
        }

        // Si el texto claramente pertenece a una pantalla de detalle con botón de aceptar/contraofertar, no dividir en filas
        if (isExplicitDetailScreen(trimmed)) {
            val detailOffer = detailOfferParser.parse(trimmed, source, timestampMillis)
            return InDriveParseResult(InDriveScreenMode.DETAIL, listOf(detailOffer))
        }

        val segmented = segmentPlainTextIntoRows(trimmed)
        if (segmented.size >= 2 || (segmented.size == 1 && looksLikeSingleListRow(segmented.first()))) {
            val offers = segmented.mapNotNull { row ->
                parseSingleListRow(row, source, timestampMillis)
            }
            if (offers.isNotEmpty()) {
                return InDriveParseResult(InDriveScreenMode.LIST, offers)
            }
        }

        val detailOffer = detailOfferParser.parse(trimmed, source, timestampMillis)
        return InDriveParseResult(InDriveScreenMode.DETAIL, listOf(detailOffer))
    }

    /**
     * Parsea UNA SOLA fila de la lista de inDrive sin mezclar jamás con otras filas.
     * Regla obligatoria: la única distancia visible en lista es recogida; tripDistanceKm y tiempos = null.
     */
    fun parseSingleListRow(
        rowText: String,
        source: CaptureSource,
        timestampMillis: Long = System.currentTimeMillis()
    ): OfferData? {
        val lines = ParsingPrimitives.normalizeLines(rowText)
        if (lines.isEmpty()) return null

        val moneyCandidates = ParsingPrimitives.extractMoneyCandidates(lines)
        val selectedFare = moneyCandidates.firstOrNull { !it.isBonus && !it.isCounterOffer }
            ?: moneyCandidates.firstOrNull { !it.isBonus }
            ?: return null

        val diagnostics = mutableListOf<String>()
        diagnostics += "Lista inDrive: viaje no visible"
        diagnostics += "Tarifa fila: ${selectedFare.currency}${ParsingPrimitives.formatDouble(selectedFare.amount)}"

        val distances = ParsingPrimitives.extractDistanceCandidates(lines)
        // En la lista de inDrive la única distancia visible pertenece a la recogida (pasajero hacia conductor)
        val pickupDistanceKm = distances.firstOrNull { it.hasApproxTilde }?.km
            ?: distances.firstOrNull()?.km
        if (pickupDistanceKm != null) {
            diagnostics += "Recogida fila: $pickupDistanceKm km"
        } else {
            diagnostics += "Recogida no visible en fila"
        }

        val (origin, destination) = ParsingPrimitives.extractOriginAndDestination(lines)
        val rating = ParsingPrimitives.extractPassengerRating(lines)
        val requestAgeSec = ParsingPrimitives.extractRequestAgeSeconds(lines)
        val isFairPrice = lines.any { it.contains("precio justo", ignoreCase = true) }

        if (isFairPrice) diagnostics += "Etiqueta: Precio justo"
        if (rating != null) diagnostics += "Pasajero: ${String.format(Locale.US, "%.2f", rating)}★"
        if (requestAgeSec != null) diagnostics += "Hace ${requestAgeSec}s"

        // Confianza honesta: nunca ALTA en modo lista porque faltan viaje y tiempo de recorrido
        val score = when {
            pickupDistanceKm != null && origin != null -> 0.58f
            pickupDistanceKm != null -> 0.50f
            else -> 0.40f
        }
        val level = if (score >= 0.45f) ConfidenceLevel.MEDIA else ConfidenceLevel.BAJA
        val completeness = if (pickupDistanceKm != null) {
            OfferCompleteness.PARCIAL
        } else {
            OfferCompleteness.INSUFICIENTE
        }

        return OfferData(
            platform = OfferParser.PLATFORM_INDRIVE,
            offeredFare = selectedFare.amount,
            currencySymbol = selectedFare.currency,
            pickupDistanceKm = pickupDistanceKm,
            tripDistanceKm = null, // Nunca visible en la lista de inDrive; prohibido inventar o tomar de otra fila
            pickupTimeMinutes = null,
            tripTimeMinutes = null,
            estimatedMinutes = null, // No confundir antigüedad ("1 min", "48 seg.") con duración del viaje
            origin = origin,
            destination = destination,
            timestampMillis = timestampMillis,
            confidenceScore = score,
            confidenceLevel = level,
            captureSource = source,
            completeness = completeness,
            status = OfferStatus.ACTIVA,
            rawText = rowText.trim(),
            parserDiagnostics = diagnostics.joinToString(" · "),
            isListPreview = true,
            passengerRating = rating,
            requestAgeSeconds = requestAgeSec,
            isFairPriceTag = isFairPrice
        )
    }

    private fun detectScreenMode(rows: List<String>, combinedText: String): InDriveScreenMode {
        if (isExplicitDetailScreen(combinedText)) {
            return InDriveScreenMode.DETAIL
        }
        val rowsWithFare = rows.count { row ->
            ParsingPrimitives.extractMoneyCandidates(ParsingPrimitives.normalizeLines(row)).isNotEmpty()
        }
        if (rowsWithFare >= 2) {
            return InDriveScreenMode.LIST
        }
        if (rowsWithFare == 1 && looksLikeSingleListRow(combinedText)) {
            return InDriveScreenMode.LIST
        }
        return InDriveScreenMode.DETAIL
    }

    private fun isExplicitDetailScreen(text: String): Boolean {
        val lower = text.lowercase(Locale.ROOT)
        val hasAcceptAction = lower.contains("aceptar por") ||
            lower.contains("ofrece tu tarifa") ||
            lower.contains("ofrecer tu tarifa") ||
            lower.contains("pasajero ofrece") ||
            Regex("""(?m)^\s*aceptar\s*$""").containsMatchIn(lower)
        val hasExplicitTripMetric = lower.contains("recorrido") ||
            lower.contains("viaje") ||
            lower.contains("trayecto")
        val approxMatches = ParsingPrimitives.extractDistanceCandidates(ParsingPrimitives.normalizeLines(text))
            .count { it.hasApproxTilde }
        // Si hay 2 o más distancias "~x km", es una lista aunque algún texto mencione aceptar
        if (approxMatches >= 2) return false
        return hasAcceptAction || hasExplicitTripMetric
    }

    private fun looksLikeSingleListRow(text: String): Boolean {
        val lines = ParsingPrimitives.normalizeLines(text)
        val hasApproxDistance = lines.any { ParsingPrimitives.APPROX_DISTANCE_LINE_REGEX.containsMatchIn(it) }
        val hasFairPrice = lines.any { it.contains("precio justo", ignoreCase = true) }
        val hasRequestAge = ParsingPrimitives.extractRequestAgeSeconds(lines) != null
        val lower = text.lowercase(Locale.ROOT)
        val hasTripKeyword = lower.contains("viaje") || lower.contains("recorrido") || lower.contains("aceptar por")
        return !hasTripKeyword && (hasApproxDistance || hasFairPrice || hasRequestAge)
    }

    private fun deduplicateAdjacentLines(lines: List<String>): List<String> {
        val out = ArrayList<String>(lines.size)
        for (line in lines) {
            if (out.lastOrNull() != line) {
                out.add(line)
            }
        }
        return out
    }
}
