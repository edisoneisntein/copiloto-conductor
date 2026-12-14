package com.example.accessibility

import android.accessibilityservice.AccessibilityService
import android.graphics.Rect
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.example.CopilotoApplication
import com.example.model.CaptureSource
import com.example.model.LogComponent
import com.example.model.LogLevel
import com.example.model.OfferCompleteness
import com.example.model.OfferData
import com.example.model.OfferStatus
import com.example.model.ProfitabilityRules
import com.example.model.ReaderSettings
import com.example.parser.InDriveScreenMode
import com.example.parser.OfferChangeClassification
import com.example.parser.ScreenTextNode
import com.example.service.CaptureService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/**
 * Servicio nativo de accesibilidad multiplataforma (Uber Driver + inDrive), estrictamente SOLO LECTURA.
 *
 * - Segmenta por filas reales (contenedores de lista RecyclerView/ListView o posición vertical)
 *   conservando texto, contentDescription, Rect de pantalla y orden de recorrido.
 * - Nunca aplana con LinkedHashSet ni mezcla datos de filas distintas de la lista de inDrive.
 * - Corre fuera del hilo principal (Dispatchers.Default) con debounce por paquete y control anti-solapamiento.
 * - Dispara respaldo OCR bajo demanda tanto en TYPE_WINDOW_STATE_CHANGED como en TYPE_WINDOW_CONTENT_CHANGED
 *   cuando un paquete soportado no produce oferta válida y ya pasó el cooldown.
 * - Descarta lecturas con errores de coherencia (Rkm/Rh absurdos o distancia < 0,3 km) registrando el error.
 * - Nunca realiza pulsaciones automáticas ni gestos.
 */
class AccessibilityReader : AccessibilityService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val lastOfferByPackage = ConcurrentHashMap<String, OfferData>()
    private val lastListFingerprintByPackage = ConcurrentHashMap<String, Pair<String, Long>>()
    private val lastAutoOcrByPackage = ConcurrentHashMap<String, Long>()
    private val lastContentScanByPackage = ConcurrentHashMap<String, Long>()
    private val isScanning = AtomicBoolean(false)

    @Volatile
    private var cachedSettings: ReaderSettings = ReaderSettings()

    override fun onServiceConnected() {
        super.onServiceConnected()
        val app = application as? CopilotoApplication ?: return
        app.offerRepository.updateRuntimeState {
            it.copy(
                isAccessibilityEnabled = true,
                isAccessibilityConnected = true
            )
        }
        serviceScope.launch {
            app.offerRepository.settings.collect { latestSettings ->
                cachedSettings = latestSettings
            }
        }
        serviceScope.launch {
            app.offerRepository.logEvent(
                level = LogLevel.INFO,
                component = LogComponent.ACCESSIBILITY,
                message = "AccessibilityReader v0.2 conectado (segmentación por filas inDrive + Uber · solo lectura)."
            )
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        val eventType = event.eventType
        if (eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED &&
            eventType != AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED
        ) {
            return
        }

        val app = application as? CopilotoApplication ?: return
        val runtime = app.offerRepository.runtimeState.value
        if (!runtime.isReaderActive) return

        val eventPkg = event.packageName?.toString()?.takeIf { it.isNotBlank() }
        if (eventPkg != null && eventPkg != this.packageName) {
            app.offerRepository.updateRuntimeState { it.copy(lastDetectedPackage = eventPkg) }
        }

        val now = System.currentTimeMillis()
        // Debounce por paquete para eventos frecuentes de contenido (evita procesar cada ráfaga de 250 ms)
        if (eventType == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED) {
            val keyPkg = eventPkg ?: "_any_"
            val prevScan = lastContentScanByPackage[keyPkg] ?: 0L
            if ((now - prevScan) < MIN_CONTENT_SCAN_INTERVAL_MS) {
                return
            }
            lastContentScanByPackage[keyPkg] = now
        }

        if (!isScanning.compareAndSet(false, true)) {
            return
        }

        serviceScope.launch {
            try {
                val nodesByPackage = captureSupportedPackagesNodes(eventPkg)
                if (nodesByPackage.isEmpty()) return@launch

                val settings = cachedSettings
                val rules = settings.rules

                for ((pkg, nodes) in nodesByPackage) {
                    if (!isPlatformEnabledInRules(pkg, rules)) continue
                    processPackageNodes(
                        app = app,
                        packageName = pkg,
                        nodes = nodes,
                        eventType = eventType,
                        now = now,
                        debounceMs = settings.debounceMillis,
                        minConfidence = settings.minConfidenceToPersist,
                        autoOcrEnabled = settings.autoOcrFallbackEnabled,
                        includeRawDump = settings.includeRawDumpInLogs,
                        overlayEnabled = settings.overlayEnabled,
                        rules = rules
                    )
                }
            } catch (t: Throwable) {
                app.offerRepository.logEvent(
                    level = LogLevel.ERROR,
                    component = LogComponent.ACCESSIBILITY,
                    message = "Error inspeccionando árbol de accesibilidad: ${t.message ?: t.javaClass.simpleName}"
                )
            } finally {
                isScanning.set(false)
            }
        }
    }

    private fun captureSupportedPackagesNodes(eventPkg: String?): Map<String, List<ScreenTextNode>> {
        val nodesByPackage = LinkedHashMap<String, MutableList<ScreenTextNode>>()
        val orderCounter = AtomicInteger(0)
        val rowGroupCounter = AtomicInteger(1)

        val interactiveWindows = runCatching { windows }.getOrNull().orEmpty()
        for (window in interactiveWindows) {
            val root = runCatching { window.root }.getOrNull() ?: continue
            val pkg = root.packageName?.toString()
            if (pkg != null && isSupportedPackage(pkg)) {
                val bucket = nodesByPackage.getOrPut(pkg) { ArrayList(64) }
                try {
                    collectStructuredNodes(
                        node = root,
                        output = bucket,
                        depth = 0,
                        currentRowGroupId = null,
                        orderCounter = orderCounter,
                        rowGroupCounter = rowGroupCounter
                    )
                } finally {
                    @Suppress("DEPRECATION")
                    runCatching { root.recycle() }
                }
            } else {
                @Suppress("DEPRECATION")
                runCatching { root.recycle() }
            }
        }

        if (eventPkg != null && isSupportedPackage(eventPkg) && !nodesByPackage.containsKey(eventPkg)) {
            val activeRoot = runCatching { rootInActiveWindow }.getOrNull()
            if (activeRoot != null) {
                val bucket = nodesByPackage.getOrPut(eventPkg) { ArrayList(64) }
                try {
                    collectStructuredNodes(
                        node = activeRoot,
                        output = bucket,
                        depth = 0,
                        currentRowGroupId = null,
                        orderCounter = orderCounter,
                        rowGroupCounter = rowGroupCounter
                    )
                } finally {
                    @Suppress("DEPRECATION")
                    runCatching { activeRoot.recycle() }
                }
            }
        }

        return nodesByPackage
    }

    private suspend fun processPackageNodes(
        app: CopilotoApplication,
        packageName: String,
        nodes: List<ScreenTextNode>,
        eventType: Int,
        now: Long,
        debounceMs: Long,
        minConfidence: Float,
        autoOcrEnabled: Boolean,
        includeRawDump: Boolean,
        overlayEnabled: Boolean,
        rules: ProfitabilityRules
    ) {
        val ocrCooldownMs = debounceMs.coerceAtLeast(MIN_AUTO_OCR_INTERVAL_MS)

        if (nodes.isEmpty()) {
            maybeTriggerAutoOcrFallback(
                app = app,
                packageName = packageName,
                now = now,
                cooldownMs = ocrCooldownMs,
                autoEnabled = autoOcrEnabled,
                reason = "Ventana de ${platformLabelForPackage(packageName)} sin texto accesible visible"
            )
            return
        }

        // Ruta especializada para inDrive: segmenta filas reales antes de parsear
        if (packageName.startsWith(PACKAGE_INDRIVE, ignoreCase = true)) {
            val segmentedRows = app.offerParser.segmentInDriveNodes(nodes)
            val inDriveResult = app.offerParser.parseInDriveSegmentedRows(
                rowBlocks = segmentedRows,
                source = CaptureSource.ACCESSIBILITY,
                timestampMillis = now
            )

            if (inDriveResult.screenMode == InDriveScreenMode.LIST && inDriveResult.offers.isNotEmpty()) {
                handleInDriveListResult(
                    app = app,
                    packageName = packageName,
                    offers = inDriveResult.offers,
                    segmentedRows = segmentedRows,
                    now = now,
                    debounceMs = debounceMs,
                    includeRawDump = includeRawDump,
                    overlayEnabled = overlayEnabled,
                    rules = rules
                )
                return
            }

            val detailCandidate = inDriveResult.offers.firstOrNull()
            if (detailCandidate != null && detailCandidate.hasMinimumOfferSignal() && detailCandidate.confidenceScore >= minConfidence) {
                handleSingleOffer(
                    app = app,
                    packageName = packageName,
                    parsed = detailCandidate,
                    joinedText = segmentedRows.joinToString("\n---\n"),
                    now = now,
                    debounceMs = debounceMs,
                    autoOcrEnabled = autoOcrEnabled,
                    includeRawDump = includeRawDump,
                    overlayEnabled = overlayEnabled,
                    rules = rules
                )
                return
            }

            triggerFallbackIfNeeded(
                app = app,
                packageName = packageName,
                joinedText = nodes.joinToString("\n") { it.text },
                eventType = eventType,
                now = now,
                ocrCooldownMs = ocrCooldownMs,
                autoOcrEnabled = autoOcrEnabled
            )
            return
        }

        // Ruta estándar para Uber Driver (preservando líneas repetidas no consecutivas)
        val joinedText = buildOrderedTextPreservingNonConsecutiveDuplicates(nodes)
        val parsed = app.offerParser.parse(
            rawText = joinedText,
            source = CaptureSource.ACCESSIBILITY,
            sourcePackage = packageName,
            timestampMillis = now
        )

        if (parsed.hasMinimumOfferSignal() && parsed.confidenceScore >= minConfidence) {
            handleSingleOffer(
                app = app,
                packageName = packageName,
                parsed = parsed,
                joinedText = joinedText,
                now = now,
                debounceMs = debounceMs,
                autoOcrEnabled = autoOcrEnabled,
                includeRawDump = includeRawDump,
                overlayEnabled = overlayEnabled,
                rules = rules
            )
        } else {
            triggerFallbackIfNeeded(
                app = app,
                packageName = packageName,
                joinedText = joinedText,
                eventType = eventType,
                now = now,
                ocrCooldownMs = ocrCooldownMs,
                autoOcrEnabled = autoOcrEnabled
            )
        }
    }

    private suspend fun handleInDriveListResult(
        app: CopilotoApplication,
        packageName: String,
        offers: List<OfferData>,
        segmentedRows: List<String>,
        now: Long,
        debounceMs: Long,
        includeRawDump: Boolean,
        overlayEnabled: Boolean,
        rules: ProfitabilityRules
    ) {
        val evaluatedAll = offers.map { app.profitabilityCalculator.evaluate(it, rules) }
        val parseErrors = evaluatedAll.filter { it.isParseError }
        if (parseErrors.isNotEmpty()) {
            app.offerRepository.logEvent(
                level = LogLevel.ERROR,
                component = LogComponent.PARSER,
                message = "Se descartaron ${parseErrors.size} fila(s) de inDrive por incoherencia económica.",
                details = parseErrors.joinToString("\n") { it.reasons.joinToString(" | ") }
            )
        }

        val ranked = app.profitabilityCalculator.evaluateAndRankInDriveList(offers, rules)
        if (ranked.isEmpty()) return

        // Anti-duplicados para el estado de la lista actual
        val fingerprint = ranked.take(5).joinToString("|") { eval ->
            val o = eval.offer
            "${o.offeredFare?.toInt() ?: 0}:${o.pickupDistanceKm ?: -1}:${o.origin.orEmpty().take(18)}"
        }
        val prevFp = lastListFingerprintByPackage[packageName]
        if (prevFp != null && prevFp.first == fingerprint && (now - prevFp.second) <= debounceMs) {
            return
        }
        lastListFingerprintByPackage[packageName] = fingerprint to now

        val bestOffer = ranked.first().offer
        val savedId = app.offerRepository.saveOffer(bestOffer)
        val savedBest = bestOffer.copy(id = savedId)
        lastOfferByPackage[packageName] = savedBest

        val rowsSummary = ranked.mapIndexed { idx, eval ->
            val o = eval.offer
            val cur = o.currencySymbol ?: "COL$"
            val fareTxt = o.offeredFare?.let { "$cur${it.toInt()}" } ?: "N/D"
            val pickTxt = o.pickupDistanceKm?.let { "~${String.format(Locale.US, "%.1f", it)} km" } ?: "sin km"
            val limTxt = when (eval.passedStrictPickup) {
                true -> "OK"
                false -> "EXCEDE"
                null -> "S/D"
            }
            val fairTxt = if (o.isFairPriceTag) " [Precio justo]" else ""
            val addrTxt = o.origin?.let { " · $it" } ?: ""
            "#${idx + 1}: $fareTxt | Recog $pickTxt ($limTxt)$fairTxt$addrTxt"
        }.joinToString("\n")

        app.offerRepository.logEvent(
            level = LogLevel.OFFER,
            component = LogComponent.ACCESSIBILITY,
            message = "[INDRIVE · LISTA] ${ranked.size} solicitudes detectadas · viaje no visible · Mejor: ${bestOffer.currencySymbol ?: "COL$"}${bestOffer.offeredFare?.toInt() ?: "N/D"} (~${bestOffer.pickupDistanceKm ?: "N/D"} km)",
            details = if (includeRawDump) {
                "$rowsSummary\n--- FILAS CRUDAS ---\n${segmentedRows.joinToString("\n---\n")}"
            } else {
                rowsSummary
            }
        )

        if (overlayEnabled && app.overlayManager.canDrawOverlays()) {
            app.overlayManager.showInDriveListSummary(
                rankedEvaluations = ranked,
                maxOfferAgeSeconds = rules.maxOfferAgeSeconds,
                persistentWhileActive = rules.overlayPersistentWhileActive,
                optionalAutoHideSeconds = rules.overlayAutoHideSeconds,
                isOcrReady = app.offerRepository.runtimeState.value.isMediaProjectionActive
            )
        }
    }

    private suspend fun handleSingleOffer(
        app: CopilotoApplication,
        packageName: String,
        parsed: OfferData,
        joinedText: String,
        now: Long,
        debounceMs: Long,
        autoOcrEnabled: Boolean,
        includeRawDump: Boolean,
        overlayEnabled: Boolean,
        rules: ProfitabilityRules
    ) {
        val previous = lastOfferByPackage[packageName]
        val changeType = app.offerParser.classifyOfferChange(
            previous = previous,
            current = parsed,
            duplicateWindowMs = debounceMs
        )
        if (changeType == OfferChangeClassification.DUPLICATE_READING) {
            return
        }

        val normalizedOffer = parsed.copy(
            status = if (changeType == OfferChangeClassification.UPDATED_OFFER) {
                OfferStatus.ACTUALIZADA
            } else {
                OfferStatus.ACTIVA
            }
        )

        val evaluation = app.profitabilityCalculator.evaluate(normalizedOffer, rules)
        if (evaluation.isParseError) {
            app.offerRepository.logEvent(
                level = LogLevel.ERROR,
                component = LogComponent.PARSER,
                message = "[${normalizedOffer.ridePlatform.shortLabel}] Lectura descartada por incoherencia económica.",
                details = evaluation.reasons.joinToString(" | ") + if (includeRawDump) "\n$joinedText" else ""
            )
            return
        }

        lastOfferByPackage[packageName] = normalizedOffer

        val savedId = app.offerRepository.saveOffer(normalizedOffer)
        val savedOffer = normalizedOffer.copy(id = savedId)

        app.offerComparisonEngine.recordDetectedOffer(savedOffer)
        val recentAll = app.offerRepository.allOffers.first()
        val comparison = app.offerComparisonEngine.compareOffers(recentAll, rules, now)

        val currency = savedOffer.currencySymbol ?: "$"
        val netStr = evaluation.netProfit?.let { String.format("%s%.0f", currency, it) } ?: "N/D"
        val tag = if (changeType == OfferChangeClassification.UPDATED_OFFER) "ACTUALIZADA" else "NUEVA"
        app.offerRepository.logEvent(
            level = LogLevel.OFFER,
            component = LogComponent.ACCESSIBILITY,
            message = "[${savedOffer.ridePlatform.shortLabel} · $tag] ${evaluation.verdict.labelEs} · Neta $netStr · Bruta $currency${savedOffer.offeredFare ?: "N/D"} · ${evaluation.totalDistanceKm ?: "N/D"} km (${evaluation.evaluationTimeMicros} µs)",
            details = if (includeRawDump) joinedText else evaluation.reasons.joinToString(" | ")
        )

        if (comparison != null) {
            app.offerRepository.logEvent(
                level = LogLevel.INFO,
                component = LogComponent.COMPARISON,
                message = comparison.comparisonSummary
            )
        }

        if (overlayEnabled && app.overlayManager.canDrawOverlays()) {
            app.overlayManager.showOfferAlert(
                evaluation = evaluation,
                comparison = comparison,
                maxOfferAgeSeconds = rules.maxOfferAgeSeconds,
                persistentWhileActive = rules.overlayPersistentWhileActive,
                optionalAutoHideSeconds = rules.overlayAutoHideSeconds,
                isOcrReady = app.offerRepository.runtimeState.value.isMediaProjectionActive
            )
        }

        if (normalizedOffer.completeness != OfferCompleteness.COMPLETA) {
            // En una solicitud abierta de inDrive, Accesibilidad ya entrega tarifa + recogida;
            // el viaje y su tiempo NO están en pantalla. Pedir OCR aquí sólo añade ruido
            // (y antes capturaba nuestro propio overlay), así que lo suprimimos.
            val hasUsableDetailOffer = !normalizedOffer.isListPreview &&
                normalizedOffer.offeredFare != null && normalizedOffer.pickupDistanceKm != null
            maybeTriggerAutoOcrFallback(
                app = app,
                packageName = packageName,
                now = now,
                cooldownMs = debounceMs.coerceAtLeast(MIN_AUTO_OCR_INTERVAL_MS),
                autoEnabled = autoOcrEnabled,
                reason = "Oferta parcial por Accesibilidad en ${platformLabelForPackage(packageName)} (faltan campos)",
                hasUsableDetailOffer = hasUsableDetailOffer
            )
        }
    }

    private suspend fun triggerFallbackIfNeeded(
        app: CopilotoApplication,
        packageName: String,
        joinedText: String,
        eventType: Int,
        now: Long,
        ocrCooldownMs: Long,
        autoOcrEnabled: Boolean
    ) {
        val eventLabel = if (eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            "cambio de ventana"
        } else {
            "cambio de contenido"
        }
        val hasOfferHint = OFFER_TRIGGER_HINTS.any { joinedText.contains(it, ignoreCase = true) }
        val reason = if (hasOfferHint) {
            "Indicio de oferta en ${platformLabelForPackage(packageName)} ($eventLabel) con nodos incompletos"
        } else {
            "Sin oferta legible por Accesibilidad en ${platformLabelForPackage(packageName)} ($eventLabel)"
        }
        maybeTriggerAutoOcrFallback(
            app = app,
            packageName = packageName,
            now = now,
            cooldownMs = ocrCooldownMs,
            autoEnabled = autoOcrEnabled,
            reason = reason
        )
    }

    private fun isPlatformEnabledInRules(pkg: String, rules: ProfitabilityRules): Boolean {
        return when {
            pkg.startsWith(PACKAGE_UBER_DRIVER, ignoreCase = true) -> rules.uberEnabled
            pkg.startsWith(PACKAGE_INDRIVE, ignoreCase = true) -> rules.inDriveEnabled
            else -> false
        }
    }

    private suspend fun maybeTriggerAutoOcrFallback(
        app: CopilotoApplication,
        packageName: String,
        now: Long,
        cooldownMs: Long,
        autoEnabled: Boolean,
        reason: String,
        hasUsableDetailOffer: Boolean = false
    ) {
        val runtime = app.offerRepository.runtimeState.value
        if (!autoEnabled || !runtime.isMediaProjectionActive || runtime.isOcrProcessing) return
        if (hasUsableDetailOffer) return
        val lastOcr = lastAutoOcrByPackage[packageName] ?: 0L
        if ((now - lastOcr) < cooldownMs) return

        lastAutoOcrByPackage[packageName] = now
        app.offerRepository.logEvent(
            level = LogLevel.INFO,
            component = LogComponent.ACCESSIBILITY,
            message = "$reason. Solicitando captura OCR única a CaptureService.",
            details = "Paquete: $packageName"
        )
        CaptureService.requestSingleOcrCapture(this, sourcePackage = packageName)
    }

    /**
     * Recorre el árbol conservando texto, contentDescription, coordenadas en pantalla (Rect),
     * orden de recorrido e identificador de fila cuando el padre es un contenedor de lista repetida
     * (RecyclerView / ListView / colección scrollable).
     */
    private fun collectStructuredNodes(
        node: AccessibilityNodeInfo?,
        output: MutableList<ScreenTextNode>,
        depth: Int,
        currentRowGroupId: Int?,
        orderCounter: AtomicInteger,
        rowGroupCounter: AtomicInteger
    ) {
        if (node == null || depth > MAX_TREE_DEPTH || output.size >= MAX_COLLECTED_NODES) return

        val bounds = Rect()
        node.getBoundsInScreen(bounds)
        val hasRenderArea = bounds.width() > 0 && bounds.height() > 0

        if (node.isVisibleToUser || hasRenderArea) {
            val nodeText = node.text?.toString()?.trim()
            if (!nodeText.isNullOrBlank()) {
                output.add(
                    ScreenTextNode(
                        text = nodeText,
                        left = bounds.left,
                        top = bounds.top,
                        right = bounds.right,
                        bottom = bounds.bottom,
                        order = orderCounter.getAndIncrement(),
                        containerRowId = currentRowGroupId
                    )
                )
            }

            val desc = node.contentDescription?.toString()?.trim()
            if (!desc.isNullOrBlank() && desc.length <= MAX_CONTENT_DESCRIPTION_LENGTH && desc != nodeText) {
                output.add(
                    ScreenTextNode(
                        text = desc,
                        left = bounds.left,
                        top = bounds.top,
                        right = bounds.right,
                        bottom = bounds.bottom,
                        order = orderCounter.getAndIncrement(),
                        containerRowId = currentRowGroupId
                    )
                )
            }
        }

        val childCount = node.childCount
        val isListContainer = currentRowGroupId == null && isLikelyListContainer(node, childCount)

        for (i in 0 until childCount) {
            if (output.size >= MAX_COLLECTED_NODES) break
            val child = node.getChild(i) ?: continue
            val childRowId = if (isListContainer) rowGroupCounter.getAndIncrement() else currentRowGroupId
            try {
                collectStructuredNodes(
                    node = child,
                    output = output,
                    depth = depth + 1,
                    currentRowGroupId = childRowId,
                    orderCounter = orderCounter,
                    rowGroupCounter = rowGroupCounter
                )
            } finally {
                @Suppress("DEPRECATION")
                runCatching { child.recycle() }
            }
        }
    }

    private fun isLikelyListContainer(node: AccessibilityNodeInfo, childCount: Int): Boolean {
        if (childCount < 2) return false
        val className = node.className?.toString()?.lowercase(Locale.ROOT).orEmpty()
        if (className.contains("recyclerview") ||
            className.contains("listview") ||
            className.contains("abslistview")
        ) {
            return true
        }
        val collectionInfo = node.collectionInfo
        return collectionInfo != null && collectionInfo.rowCount >= 2 && node.isScrollable
    }

    private fun buildOrderedTextPreservingNonConsecutiveDuplicates(nodes: List<ScreenTextNode>): String {
        val sorted = nodes.sortedWith(compareBy<ScreenTextNode>({ it.top }, { it.left }, { it.order }))
        val out = ArrayList<String>(sorted.size)
        for (n in sorted) {
            val cleaned = n.text.replace('\u00A0', ' ').replace(Regex("\\s+"), " ").trim()
            if (cleaned.isNotBlank() && out.lastOrNull() != cleaned) {
                out.add(cleaned)
            }
        }
        return out.joinToString("\n")
    }

    override fun onInterrupt() {
        val app = application as? CopilotoApplication ?: return
        serviceScope.launch {
            app.offerRepository.logEvent(
                level = LogLevel.WARN,
                component = LogComponent.ACCESSIBILITY,
                message = "AccessibilityReader interrumpido por el sistema."
            )
        }
    }

    override fun onDestroy() {
        val app = application as? CopilotoApplication
        app?.offerRepository?.updateRuntimeState {
            it.copy(isAccessibilityConnected = false)
        }
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        const val PACKAGE_UBER_DRIVER = "com.ubercab.driver"
        const val PACKAGE_INDRIVE = "sinet.startup.inDriver"

        val TARGET_PACKAGES = setOf(
            PACKAGE_UBER_DRIVER,
            "com.ubercab.driver.beta",
            PACKAGE_INDRIVE,
            "sinet.startup.inDriver.beta"
        )

        fun isSupportedPackage(pkg: String): Boolean {
            return pkg in TARGET_PACKAGES ||
                pkg.startsWith(PACKAGE_UBER_DRIVER, ignoreCase = true) ||
                pkg.startsWith(PACKAGE_INDRIVE, ignoreCase = true)
        }

        fun platformLabelForPackage(pkg: String): String = when {
            pkg.startsWith(PACKAGE_UBER_DRIVER, ignoreCase = true) -> "Uber Driver"
            pkg.startsWith(PACKAGE_INDRIVE, ignoreCase = true) -> "inDrive"
            else -> pkg
        }

        private const val MAX_TREE_DEPTH = 24
        private const val MAX_COLLECTED_NODES = 180
        private const val MAX_CONTENT_DESCRIPTION_LENGTH = 500
        private const val MIN_CONTENT_SCAN_INTERVAL_MS = 450L
        private const val MIN_AUTO_OCR_INTERVAL_MS = 4500L
        private val OFFER_TRIGGER_HINTS = listOf(
            "aceptar", "accept", "exclusivo", "radar de viajes", "trip radar", "uberx",
            "solicitud", "indrive", "ofrecer", "ofrece tu tarifa", "pasajero ofrece",
            "precio justo", "col$"
        )
    }
}
