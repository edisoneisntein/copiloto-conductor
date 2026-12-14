package com.example.service

import android.app.Activity
import android.app.Notification
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.example.CopilotoApplication
import com.example.capture.ScreenCaptureManager
import com.example.model.CaptureSource
import com.example.model.LogComponent
import com.example.model.LogLevel
import com.example.model.OfferData
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Servicio nativo en primer plano que coordina:
 * - NotificationManager (notificación persistente transparente).
 * - ScreenCaptureManager (MediaProjection bajo demanda).
 * - OcrProcessor (ML Kit) + OfferParser + ProfitabilityCalculator + OfferComparisonEngine.
 * - OverlayManager (tarjeta inteligente sobre Uber Driver e inDrive).
 */
class CaptureService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var screenCaptureManager: ScreenCaptureManager? = null
    private lateinit var notificationManager: NotificationManager
    private var lastOcrText: String? = null
    private var lastOcrTextAtMillis: Long = 0L

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        notificationManager = NotificationManager(this)
        notificationManager.ensureChannelCreated()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val app = application as CopilotoApplication

        when (intent?.action) {
            ACTION_STOP -> {
                stopReaderCompletely(app, reason = "Detenido por el usuario")
                return START_NOT_STICKY
            }

            ACTION_CAPTURE_OCR_ONCE -> {
                val sourcePkg = intent.getStringExtra(EXTRA_SOURCE_PACKAGE)
                triggerSingleOcrCapture(app, sourcePkg)
                return START_STICKY
            }

            ACTION_START_WITH_PROJECTION -> {
                val resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED)
                val projectionData = extractProjectionIntent(intent)

                if (resultCode != Activity.RESULT_OK || projectionData == null) {
                    serviceScope.launch {
                        app.offerRepository.logEvent(
                            level = LogLevel.ERROR,
                            component = LogComponent.CAPTURE,
                            message = "Autorización de MediaProjection inválida o cancelada."
                        )
                    }
                    if (!app.offerRepository.runtimeState.value.isReaderActive) {
                        stopSelf()
                    }
                    return START_NOT_STICKY
                }

                val started = startForegroundSafely(
                    notification = notificationManager.buildActiveReaderNotification(isOcrReady = true),
                    withMediaProjectionType = true
                )
                if (!started) {
                    stopReaderCompletely(app, reason = "No se pudo iniciar el servicio en primer plano (MediaProjection)")
                    return START_NOT_STICKY
                }

                screenCaptureManager?.release()
                val manager = ScreenCaptureManager(
                    context = applicationContext,
                    onProjectionStopped = { reason ->
                        serviceScope.launch {
                            app.offerRepository.updateRuntimeState {
                                it.copy(isMediaProjectionActive = false)
                            }
                            app.offerRepository.logEvent(
                                level = LogLevel.WARN,
                                component = LogComponent.CAPTURE,
                                message = reason
                            )
                            notificationManager.updateActiveNotification(isOcrReady = false)
                        }
                    }
                )

                val initResult = manager.initialize(resultCode, projectionData)
                if (initResult.isSuccess) {
                    screenCaptureManager = manager
                    app.offerRepository.updateRuntimeState {
                        it.copy(
                            isReaderActive = true,
                            isMediaProjectionActive = true,
                            lastErrorMessage = null
                        )
                    }
                    serviceScope.launch {
                        app.offerRepository.logEvent(
                            level = LogLevel.INFO,
                            component = LogComponent.CAPTURE,
                            message = "Lector v0.2 activo (Uber + inDrive): Accesibilidad + MediaProjection OCR bajo demanda."
                        )
                    }
                } else {
                    val errorMsg = initResult.exceptionOrNull()?.message ?: "Error desconocido al abrir MediaProjection"
                    app.offerRepository.updateRuntimeState {
                        it.copy(
                            isMediaProjectionActive = false,
                            lastErrorMessage = errorMsg
                        )
                    }
                    serviceScope.launch {
                        app.offerRepository.logEvent(
                            level = LogLevel.ERROR,
                            component = LogComponent.CAPTURE,
                            message = "Error al iniciar MediaProjection: $errorMsg"
                        )
                    }
                }
                return START_STICKY
            }

            ACTION_START_ACCESSIBILITY_ONLY, null -> {
                val ocrReady = screenCaptureManager?.isActive == true
                val started = startForegroundSafely(
                    notification = notificationManager.buildActiveReaderNotification(isOcrReady = ocrReady),
                    withMediaProjectionType = ocrReady
                )
                if (!started) {
                    stopReaderCompletely(app, reason = "No se pudo iniciar el servicio en primer plano")
                    return START_NOT_STICKY
                }

                app.offerRepository.updateRuntimeState {
                    it.copy(
                        isReaderActive = true,
                        isMediaProjectionActive = ocrReady,
                        lastErrorMessage = null
                    )
                }
                serviceScope.launch {
                    app.offerRepository.logEvent(
                        level = LogLevel.INFO,
                        component = LogComponent.SYSTEM,
                        message = if (ocrReady) {
                            "Lector v0.2 activo para Uber Driver + inDrive (Accesibilidad + OCR)."
                        } else {
                            "Lector v0.2 activo en modo Accesibilidad (Uber Driver + inDrive). Autoriza MediaProjection para OCR."
                        }
                    )
                }
                return START_STICKY
            }

            else -> return START_STICKY
        }
    }

    /** Rangos coherentes COP: evita que ruido OCR ("COL$180", "20 km") se convierta en oferta. */
    private fun hasInvalidOcrRange(app: CopilotoApplication, offer: OfferData): Boolean {
        val fareInvalid = offer.offeredFare?.let { !app.ocrProcessor.isValidFare(it) } ?: false
        val distanceInvalid = listOfNotNull(offer.pickupDistanceKm, offer.tripDistanceKm)
            .any { !app.ocrProcessor.isValidDistanceKm(it) }
        return fareInvalid || distanceInvalid
    }

    private fun triggerSingleOcrCapture(app: CopilotoApplication, sourcePackage: String?) {
        val manager = screenCaptureManager
        if (manager == null || !manager.isActive) {
            serviceScope.launch {
                app.offerRepository.logEvent(
                    level = LogLevel.WARN,
                    component = LogComponent.OCR,
                    message = "Captura OCR omitida: el permiso MediaProjection no está activo."
                )
            }
            return
        }

        if (app.offerRepository.runtimeState.value.isOcrProcessing) {
            return
        }

        serviceScope.launch {
            app.offerRepository.updateRuntimeState { it.copy(isOcrProcessing = true) }
            // Rect de nuestra tarjeta para excluirlo del OCR por geometría, y ocultamiento con espera de 2 frames.
            val exclusionRect = app.overlayManager.getOverlayScreenRect()
            app.overlayManager.hideForCapture()
            try {
                app.offerRepository.logEvent(
                    level = LogLevel.INFO,
                    component = LogComponent.OCR,
                    message = "Ejecutando captura única de pantalla para ML Kit OCR..."
                )

                val frameResult = manager.captureSingleFrame()
                if (frameResult.isFailure) {
                    val err = frameResult.exceptionOrNull()?.message ?: "Error capturando fotograma"
                    app.offerRepository.logEvent(
                        level = LogLevel.ERROR,
                        component = LogComponent.CAPTURE,
                        message = "Fallo en captura de pantalla: $err"
                    )
                    return@launch
                }

                val bitmap = frameResult.getOrThrow()
                val ocrResult = app.ocrProcessor.recognizeAndRecycle(bitmap, listOfNotNull(exclusionRect))
                if (ocrResult.isFailure) {
                    val err = ocrResult.exceptionOrNull()?.message ?: "Error ejecutando ML Kit OCR"
                    app.offerRepository.logEvent(
                        level = LogLevel.ERROR,
                        component = LogComponent.OCR,
                        message = "Fallo en ML Kit Text Recognition: $err"
                    )
                    return@launch
                }

                val recognized = ocrResult.getOrThrow()
                if (app.ocrProcessor.isSelfUiCapture(recognized.fullText)) {
                    app.offerRepository.logEvent(
                        level = LogLevel.WARN,
                        component = LogComponent.OCR,
                        message = "Captura descartada: la pantalla contiene texto de la propia app (overlay/Registros). Evitando bucle de autolesión OCR."
                    )
                    return@launch
                }
                val dedupNow = System.currentTimeMillis()
                if (app.ocrProcessor.isDuplicateCapture(
                        recognized.fullText, lastOcrText, lastOcrTextAtMillis, dedupNow
                    )
                ) {
                    app.offerRepository.logEvent(
                        level = LogLevel.WARN,
                        component = LogComponent.OCR,
                        message = "Captura duplicada en menos de 1 s: descartada para evitar ofertas falsas repetidas."
                    )
                    return@launch
                }
                lastOcrText = recognized.fullText
                lastOcrTextAtMillis = dedupNow
                if (recognized.fullText.isBlank()) {
                    app.offerRepository.logEvent(
                        level = LogLevel.WARN,
                        component = LogComponent.OCR,
                        message = "OCR finalizado (${recognized.processingTimeMs}ms) sin texto legible en pantalla."
                    )
                    return@launch
                }

                val now = System.currentTimeMillis()
                val settings = app.offerRepository.settings.first()
                val detectedPlatform = app.offerParser.detectPlatform(recognized.fullText, sourcePackage)

                if (detectedPlatform == com.example.parser.OfferParser.PLATFORM_INDRIVE) {
                    val inDriveResult = app.offerParser.parseInDriveScreen(
                        rawText = recognized.fullText,
                        source = CaptureSource.OCR,
                        timestampMillis = now
                    )
                    if (inDriveResult.screenMode == com.example.parser.InDriveScreenMode.LIST && inDriveResult.offers.isNotEmpty()) {
                        val (validRows, invalidRows) = inDriveResult.offers.partition { !hasInvalidOcrRange(app, it) }
                        if (invalidRows.isNotEmpty()) {
                            app.offerRepository.logEvent(
                                level = LogLevel.WARN,
                                component = LogComponent.OCR,
                                message = "[INDRIVE] ${invalidRows.size} fila(s) descartada(s) por tarifa/distancia fuera de rango coherente."
                            )
                        }
                        val ranked = app.profitabilityCalculator.evaluateAndRankInDriveList(
                            validRows,
                            settings.rules
                        )
                        if (ranked.isEmpty()) {
                            app.offerRepository.logEvent(
                                level = LogLevel.ERROR,
                                component = LogComponent.OCR,
                                message = "[INDRIVE] OCR descartado por incoherencia económica en las filas."
                            )
                            return@launch
                        }
                        val bestOffer = ranked.first().offer
                        app.offerRepository.saveOffer(bestOffer)
                        val summaryLines = ranked.take(5).mapIndexed { idx, ev ->
                            val o = ev.offer
                            "#${idx + 1} ${o.currencySymbol ?: "COL$"}${o.offeredFare?.toInt() ?: "N/D"} · Recog ~${o.pickupDistanceKm ?: "N/D"} km · ${o.origin ?: "Sin dir."}"
                        }.joinToString("\n")
                        app.offerRepository.logEvent(
                            level = LogLevel.OFFER,
                            component = LogComponent.OCR,
                            message = "[INDRIVE · LISTA OCR] ${ranked.size} filas (${recognized.processingTimeMs}ms) · viaje no visible",
                            details = summaryLines
                        )
                        if (settings.overlayEnabled && app.overlayManager.canDrawOverlays()) {
                            app.overlayManager.showInDriveListSummary(
                                rankedEvaluations = ranked,
                                maxOfferAgeSeconds = settings.rules.maxOfferAgeSeconds,
                                persistentWhileActive = settings.rules.overlayPersistentWhileActive,
                                optionalAutoHideSeconds = settings.rules.overlayAutoHideSeconds,
                                isOcrReady = manager.isActive
                            )
                        }
                        return@launch
                    }
                }

                val parsed = app.offerParser.parse(
                    rawText = recognized.fullText,
                    source = CaptureSource.OCR,
                    sourcePackage = sourcePackage,
                    timestampMillis = now
                )
                if (hasInvalidOcrRange(app, parsed)) {
                    app.offerRepository.logEvent(
                        level = LogLevel.WARN,
                        component = LogComponent.OCR,
                        message = "[${parsed.ridePlatform.shortLabel}] OCR descartado: tarifa o distancia fuera de rango coherente (${recognized.processingTimeMs}ms)."
                    )
                    return@launch
                }
                val evaluation = app.profitabilityCalculator.evaluate(parsed, settings.rules)
                if (evaluation.isParseError) {
                    app.offerRepository.logEvent(
                        level = LogLevel.ERROR,
                        component = LogComponent.OCR,
                        message = "[${parsed.ridePlatform.shortLabel}] Lectura OCR (${recognized.processingTimeMs}ms) descartada por incoherencia económica.",
                        details = evaluation.reasons.joinToString(" | ")
                    )
                    return@launch
                }

                val savedId = app.offerRepository.saveOffer(parsed)
                val savedOffer = parsed.copy(id = savedId)

                app.offerComparisonEngine.recordDetectedOffer(savedOffer)
                val recentAll = app.offerRepository.allOffers.first()
                val comparison = app.offerComparisonEngine.compareOffers(recentAll, settings.rules, now)

                app.offerRepository.logEvent(
                    level = if (parsed.hasMinimumOfferSignal()) LogLevel.OFFER else LogLevel.INFO,
                    component = LogComponent.OCR,
                    message = "[${savedOffer.ridePlatform.shortLabel}] OCR (${recognized.processingTimeMs}ms) · ${evaluation.verdict.labelEs} · tarifa=${parsed.currencySymbol ?: ""}${parsed.offeredFare ?: "N/D"} · km=${evaluation.totalDistanceKm ?: "N/D"}",
                    details = evaluation.reasons.joinToString(" | ")
                )

                if (settings.overlayEnabled && app.overlayManager.canDrawOverlays() && parsed.hasMinimumOfferSignal()) {
                    app.overlayManager.showOfferAlert(
                        evaluation = evaluation,
                        comparison = comparison,
                        maxOfferAgeSeconds = settings.rules.maxOfferAgeSeconds,
                        persistentWhileActive = settings.rules.overlayPersistentWhileActive,
                        optionalAutoHideSeconds = settings.rules.overlayAutoHideSeconds,
                        isOcrReady = manager.isActive
                    )
                }
            } catch (t: Throwable) {
                app.offerRepository.logEvent(
                    level = LogLevel.ERROR,
                    component = LogComponent.OCR,
                    message = "Excepción inesperada durante lectura OCR: ${t.message ?: t.javaClass.simpleName}"
                )
            } finally {
                app.overlayManager.restoreAfterCapture()
                app.offerRepository.updateRuntimeState { it.copy(isOcrProcessing = false) }
            }
        }
    }

    private fun stopReaderCompletely(app: CopilotoApplication, reason: String) {
        screenCaptureManager?.release()
        screenCaptureManager = null
        app.overlayManager.hide()
        app.offerRepository.updateRuntimeState {
            it.copy(
                isReaderActive = false,
                isMediaProjectionActive = false,
                isOcrProcessing = false,
                isOverlayVisible = false
            )
        }
        serviceScope.launch {
            app.offerRepository.logEvent(
                level = LogLevel.INFO,
                component = LogComponent.SYSTEM,
                message = "Lector detenido: $reason."
            )
        }
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun startForegroundSafely(
        notification: Notification,
        withMediaProjectionType: Boolean
    ): Boolean {
        return try {
            val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                if (withMediaProjectionType) {
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
                } else {
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
                }
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                if (withMediaProjectionType) {
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
                } else {
                    0
                }
            } else {
                0
            }
            ServiceCompat.startForeground(this, NotificationManager.FOREGROUND_NOTIFICATION_ID, notification, type)
            true
        } catch (t: Throwable) {
            val app = application as? CopilotoApplication
            serviceScope.launch {
                app?.offerRepository?.logEvent(
                    level = LogLevel.ERROR,
                    component = LogComponent.SYSTEM,
                    message = "Error al iniciar ForegroundService: ${t.message ?: t.javaClass.simpleName}"
                )
            }
            false
        }
    }

    @Suppress("DEPRECATION")
    private fun extractProjectionIntent(intent: Intent): Intent? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(EXTRA_PROJECTION_DATA, Intent::class.java)
        } else {
            intent.getParcelableExtra(EXTRA_PROJECTION_DATA)
        }
    }

    override fun onDestroy() {
        screenCaptureManager?.release()
        screenCaptureManager = null
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        const val ACTION_START_ACCESSIBILITY_ONLY = "com.example.action.START_ACCESSIBILITY_ONLY"
        const val ACTION_START_WITH_PROJECTION = "com.example.action.START_WITH_PROJECTION"
        const val ACTION_CAPTURE_OCR_ONCE = "com.example.action.CAPTURE_OCR_ONCE"
        const val ACTION_STOP = "com.example.action.STOP"

        private const val EXTRA_RESULT_CODE = "extra_result_code"
        private const val EXTRA_PROJECTION_DATA = "extra_projection_data"
        private const val EXTRA_SOURCE_PACKAGE = "extra_source_package"

        fun startAccessibilityOnly(context: Context) {
            val intent = Intent(context, CaptureService::class.java).apply {
                action = ACTION_START_ACCESSIBILITY_ONLY
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun startWithProjection(context: Context, resultCode: Int, data: Intent) {
            val intent = Intent(context, CaptureService::class.java).apply {
                action = ACTION_START_WITH_PROJECTION
                putExtra(EXTRA_RESULT_CODE, resultCode)
                putExtra(EXTRA_PROJECTION_DATA, data)
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun requestSingleOcrCapture(context: Context, sourcePackage: String? = null) {
            val intent = Intent(context, CaptureService::class.java).apply {
                action = ACTION_CAPTURE_OCR_ONCE
                if (sourcePackage != null) {
                    putExtra(EXTRA_SOURCE_PACKAGE, sourcePackage)
                }
            }
            context.startService(intent)
        }

        fun stop(context: Context) {
            val intent = Intent(context, CaptureService::class.java).apply {
                action = ACTION_STOP
            }
            context.startService(intent)
        }
    }
}
