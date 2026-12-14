package com.example.overlay

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.Rect
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.TypedValue
import android.view.Choreographer
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import com.example.model.OfferStatus
import com.example.model.RidePlatform
import com.example.profitability.MultiPlatformComparison
import com.example.profitability.ProfitabilityEvaluation
import com.example.profitability.ProfitabilityVerdict
import java.util.Locale
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.math.abs

/**
 * OverlayManager inteligente sobre Uber Driver e inDrive usando SYSTEM_ALERT_WINDOW.
 *
 * Comportamiento:
 * - Semáforo de 4 colores: VERDE (RENTABLE), AMARILLO (REGULAR), ROJO (NO RENTABLE),
 *   GRIS (DATOS INSUFICIENTES / PARCIAL).
 * - En ofertas completas muestra los 10 indicadores económicos.
 * - En modo lista de inDrive muestra claramente "Lista inDrive: viaje no visible" con semáforo GRIS
 *   y un resumen compacto de las 3 mejores filas evaluadas por recogida y tarifa, sin inventar viaje.
 * - Descarta lecturas marcadas como error de parseo (isParseError = true).
 * - Permanece visible mientras la oferta esté vigente, actualizando a VENCIDA al expirar;
 *   es movible, minimizable y cerrable manualmente sin bloquear controles subyacentes.
 */
class OverlayManager(
    private val context: Context,
    private val onManualOcrTrigger: () -> Unit,
    private val onDismissRequested: () -> Unit,
    private val onVisibilityChanged: (Boolean) -> Unit
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager

    private var rootContainer: LinearLayout? = null
    private var detailsContainer: LinearLayout? = null
    private var platformBadge: TextView? = null
    private var verdictBadge: TextView? = null
    private var stateBadge: TextView? = null
    private var minimizeBtn: TextView? = null

    private var fareAndNetText: TextView? = null
    private var distancesText: TextView? = null
    private var profitabilityText: TextView? = null
    private var confidenceText: TextView? = null
    private var comparisonBannerText: TextView? = null
    private var ocrButton: TextView? = null
    private var layoutParams: WindowManager.LayoutParams? = null

    private var isMinimized: Boolean = false
    private var expireRunnable: Runnable? = null
    private var autoHideRunnable: Runnable? = null

    val isVisible: Boolean
        get() = rootContainer != null

    fun canDrawOverlays(): Boolean = Settings.canDrawOverlays(context)

    /**
     * Oculta temporalmente la tarjeta antes de una captura OCR. Sin esto, MediaProjection
     * lee el propio overlay ("Recog. x km Viaje N/Dkm", "Mejor fila: COL$...") y el parser
     * termina inventando datos a partir de nuestra propia tarjeta.
     */
    fun hideForCapture() {
        val view = rootContainer ?: return
        val done = CountDownLatch(1)
        mainHandler.post {
            view.visibility = View.GONE
            // SurfaceFlinger puede conservar el frame anterior: esperar 2 frames antes de capturar.
            val choreographer = Choreographer.getInstance()
            var frames = 0
            fun waitFrames() {
                choreographer.postFrameCallback {
                    frames++
                    if (frames >= 2) done.countDown() else waitFrames()
                }
            }
            waitFrames()
        }
        runCatching { done.await(1_200, TimeUnit.MILLISECONDS) }
    }

    /** Rect de la tarjeta en coordenadas de pantalla, para excluirlo del OCR por geometría. */
    fun getOverlayScreenRect(): Rect? {
        val view = rootContainer ?: return null
        fun rectOf(): Rect {
            val loc = IntArray(2)
            view.getLocationOnScreen(loc)
            return Rect(loc[0], loc[1], loc[0] + view.width, loc[1] + view.height)
        }
        if (Looper.myLooper() == Looper.getMainLooper()) return rectOf()
        val holder = arrayOfNulls<Rect>(1)
        val done = CountDownLatch(1)
        mainHandler.post {
            holder[0] = rectOf()
            done.countDown()
        }
        return if (runCatching { done.await(1_000, TimeUnit.MILLISECONDS) }.getOrDefault(false)) holder[0] else null
    }

    /** Restaura la tarjeta tras la captura OCR (si sigue existiendo). */
    fun restoreAfterCapture() {
        val view = rootContainer ?: return
        if (Looper.myLooper() == Looper.getMainLooper()) {
            view.visibility = View.VISIBLE
            return
        }
        mainHandler.post { view.visibility = View.VISIBLE }
    }

    fun showOfferAlert(
        evaluation: ProfitabilityEvaluation,
        comparison: MultiPlatformComparison?,
        maxOfferAgeSeconds: Int = 30,
        persistentWhileActive: Boolean = true,
        optionalAutoHideSeconds: Int = 0,
        isOcrReady: Boolean = false
    ) {
        if (evaluation.isParseError) return
        if (evaluation.offer.isListPreview) {
            showInDriveListSummary(
                rankedEvaluations = listOf(evaluation),
                maxOfferAgeSeconds = maxOfferAgeSeconds,
                persistentWhileActive = persistentWhileActive,
                optionalAutoHideSeconds = optionalAutoHideSeconds,
                isOcrReady = isOcrReady
            )
            return
        }

        mainHandler.post {
            if (!canDrawOverlays()) {
                onVisibilityChanged(false)
                return@post
            }
            cancelScheduledRunnables()

            if (rootContainer == null) {
                isMinimized = false
                createAndAttachView()
            }
            if (rootContainer == null) {
                onVisibilityChanged(false)
                return@post
            }

            bindEvaluation(evaluation, comparison, isOcrReady, isExpiredNow = false)
            scheduleLifecycleTimers(maxOfferAgeSeconds, persistentWhileActive, optionalAutoHideSeconds)
            onVisibilityChanged(true)
        }
    }

    /**
     * Muestra en la tarjeta flotante la mejor solicitud y el top 3 compacto de la lista de inDrive,
     * siempre en semáforo GRIS con el aviso "Lista inDrive: viaje no visible".
     */
    fun showInDriveListSummary(
        rankedEvaluations: List<ProfitabilityEvaluation>,
        maxOfferAgeSeconds: Int = 30,
        persistentWhileActive: Boolean = true,
        optionalAutoHideSeconds: Int = 0,
        isOcrReady: Boolean = false
    ) {
        val valid = rankedEvaluations.filterNot { it.isParseError }
        if (valid.isEmpty()) return

        mainHandler.post {
            if (!canDrawOverlays()) {
                onVisibilityChanged(false)
                return@post
            }
            cancelScheduledRunnables()

            if (rootContainer == null) {
                isMinimized = false
                createAndAttachView()
            }
            if (rootContainer == null) {
                onVisibilityChanged(false)
                return@post
            }

            bindInDriveListSummary(valid, isOcrReady)
            scheduleLifecycleTimers(maxOfferAgeSeconds, persistentWhileActive, optionalAutoHideSeconds)
            onVisibilityChanged(true)
        }
    }

    private fun scheduleLifecycleTimers(
        maxOfferAgeSeconds: Int,
        persistentWhileActive: Boolean,
        optionalAutoHideSeconds: Int
    ) {
        val expireTask = Runnable {
            markCurrentOfferExpired()
        }
        expireRunnable = expireTask
        mainHandler.postDelayed(expireTask, maxOfferAgeSeconds.coerceIn(10, 300) * 1000L)

        if (!persistentWhileActive && optionalAutoHideSeconds > 0) {
            val hideTask = Runnable { hide() }
            autoHideRunnable = hideTask
            mainHandler.postDelayed(hideTask, optionalAutoHideSeconds * 1000L)
        }
    }

    fun markCurrentOfferExpired() {
        mainHandler.post {
            if (rootContainer == null) return@post
            val gray = Color.parseColor("#94A3B8")
            stateBadge?.apply {
                text = "VENCIDA"
                setTextColor(gray)
            }
            rootContainer?.background = GradientDrawable().apply {
                setColor(Color.parseColor("#EC0B1018"))
                cornerRadius = dp(15).toFloat()
                setStroke(dp(1), gray)
            }
        }
    }

    fun hide() {
        mainHandler.post {
            cancelScheduledRunnables()
            val view = rootContainer ?: return@post
            runCatching { windowManager.removeView(view) }
            rootContainer = null
            detailsContainer = null
            platformBadge = null
            verdictBadge = null
            stateBadge = null
            minimizeBtn = null
            fareAndNetText = null
            distancesText = null
            profitabilityText = null
            confidenceText = null
            comparisonBannerText = null
            ocrButton = null
            layoutParams = null
            isMinimized = false
            onVisibilityChanged(false)
        }
    }

    private fun cancelScheduledRunnables() {
        expireRunnable?.let { mainHandler.removeCallbacks(it) }
        autoHideRunnable?.let { mainHandler.removeCallbacks(it) }
        expireRunnable = null
        autoHideRunnable = null
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun createAndAttachView() {
        val overlayType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        val widthPx = (context.resources.displayMetrics.widthPixels * 0.90f)
            .toInt()
            .coerceIn(dp(276), dp(390))

        val params = WindowManager.LayoutParams(
            widthPx,
            WindowManager.LayoutParams.WRAP_CONTENT,
            overlayType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            x = 0
            y = dp(72)
        }

        val container = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(13), dp(10), dp(13), dp(10))
            elevation = dp(10).toFloat()
        }

        val topRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val platBadge = TextView(context).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            setPadding(dp(7), dp(3), dp(7), dp(3))
        }

        val verdBadge = TextView(context).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            setPadding(dp(8), dp(3), dp(8), dp(3))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { marginStart = dp(6) }
        }

        val statusTxt = TextView(context).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f)
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            setPadding(dp(6), 0, 0, 0)
        }

        val spacer = View(context).apply {
            layoutParams = LinearLayout.LayoutParams(0, 1, 1f)
        }

        val minButton = TextView(context).apply {
            text = "—"
            setTextColor(Color.parseColor("#CBD5E1"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setPadding(dp(9), dp(2), dp(6), dp(2))
            contentDescription = "Minimizar o expandir tarjeta flotante"
            setOnClickListener {
                toggleMinimized()
            }
        }

        val closeBtn = TextView(context).apply {
            text = "✕"
            setTextColor(Color.parseColor("#F8FAFC"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setPadding(dp(6), dp(2), dp(2), dp(2))
            contentDescription = "Cerrar alerta flotante"
            setOnClickListener {
                hide()
                onDismissRequested()
            }
        }

        topRow.addView(platBadge)
        topRow.addView(verdBadge)
        topRow.addView(statusTxt)
        topRow.addView(spacer)
        topRow.addView(minButton)
        topRow.addView(closeBtn)

        val details = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(6), 0, 0)
        }

        val fareNet = TextView(context).apply {
            setTextColor(Color.parseColor("#F8FAFC"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f)
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        }

        val distView = TextView(context).apply {
            setTextColor(Color.parseColor("#E2E8F0"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL)
            setPadding(0, dp(4), 0, 0)
        }

        val profitView = TextView(context).apply {
            setTextColor(Color.parseColor("#E2E8F0"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            setPadding(0, dp(3), 0, 0)
        }

        val confView = TextView(context).apply {
            setTextColor(Color.parseColor("#94A3B8"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
            setPadding(0, dp(3), 0, dp(4))
        }

        val compareText = TextView(context).apply {
            visibility = View.GONE
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            setPadding(dp(8), dp(5), dp(8), dp(5))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(4) }
        }

        val ocrTrigger = TextView(context).apply {
            text = "OCR ÚNICO"
            gravity = Gravity.CENTER
            visibility = View.GONE
            setTextColor(Color.parseColor("#080C12"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            setPadding(dp(10), dp(5), dp(10), dp(5))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#38BDF8"))
                cornerRadius = dp(7).toFloat()
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(6) }
            contentDescription = "Ejecutar lectura OCR única"
            setOnClickListener { onManualOcrTrigger() }
        }

        details.addView(fareNet)
        details.addView(distView)
        details.addView(profitView)
        details.addView(confView)
        details.addView(compareText)
        details.addView(ocrTrigger)

        container.addView(topRow)
        container.addView(details)

        var initialX = 0
        var initialY = 0
        var initialTouchX = 0f
        var initialTouchY = 0f

        container.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    initialX = params.x
                    initialY = params.y
                    initialTouchX = event.rawX
                    initialTouchY = event.rawY
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    params.x = initialX + (event.rawX - initialTouchX).toInt()
                    params.y = initialY + (event.rawY - initialTouchY).toInt()
                    runCatching { windowManager.updateViewLayout(container, params) }
                    true
                }
                else -> false
            }
        }

        runCatching {
            windowManager.addView(container, params)
            rootContainer = container
            detailsContainer = details
            platformBadge = platBadge
            verdictBadge = verdBadge
            stateBadge = statusTxt
            minimizeBtn = minButton
            fareAndNetText = fareNet
            distancesText = distView
            profitabilityText = profitView
            confidenceText = confView
            comparisonBannerText = compareText
            ocrButton = ocrTrigger
            layoutParams = params
        }.onFailure {
            rootContainer = null
        }
    }

    private fun toggleMinimized() {
        isMinimized = !isMinimized
        detailsContainer?.visibility = if (isMinimized) View.GONE else View.VISIBLE
        minimizeBtn?.text = if (isMinimized) "+" else "—"
    }

    private fun bindInDriveListSummary(
        rankedEvaluations: List<ProfitabilityEvaluation>,
        isOcrReady: Boolean
    ) {
        val best = rankedEvaluations.first()
        val grayAccent = Color.parseColor("#94A3B8")
        val inDriveBg = Color.parseColor("#2E4600")
        val inDriveFg = Color.parseColor("#C1F11D")

        rootContainer?.background = GradientDrawable().apply {
            setColor(Color.parseColor("#F4080D14"))
            cornerRadius = dp(15).toFloat()
            setStroke(dp(2), grayAccent)
        }

        platformBadge?.apply {
            text = "INDRIVE"
            setTextColor(inDriveFg)
            background = GradientDrawable().apply {
                setColor(inDriveBg)
                cornerRadius = dp(6).toFloat()
                setStroke(dp(1), inDriveFg.withAlpha(110))
            }
        }

        verdictBadge?.apply {
            text = "PARCIAL"
            setTextColor(Color.parseColor("#080C12"))
            background = GradientDrawable().apply {
                setColor(grayAccent)
                cornerRadius = dp(6).toFloat()
            }
        }

        stateBadge?.apply {
            text = "LISTA (${rankedEvaluations.size})"
            setTextColor(Color.parseColor("#38BDF8"))
        }

        val bestOffer = best.offer
        val bestCurrency = bestOffer.currencySymbol ?: "COL$"
        val bestFareStr = bestOffer.offeredFare?.let { formatMoney(bestCurrency, it) } ?: "N/D"
        val bestPickupStr = bestOffer.pickupDistanceKm?.let { "~${String.format(Locale.US, "%.1f", it)} km" } ?: "Recog. N/D"
        val pickupBadge = when (best.passedStrictPickup) {
            true -> "OK"
            false -> "LEJOS"
            null -> "S/D"
        }
        fareAndNetText?.text = "Mejor fila: $bestFareStr · $bestPickupStr ($pickupBadge)"
        fareAndNetText?.setTextColor(Color.parseColor("#E2E8F0"))

        distancesText?.text = "Lista inDrive: viaje no visible (abre una fila para rentabilidad)"

        val top3Lines = rankedEvaluations.take(3).mapIndexed { index, eval ->
            val o = eval.offer
            val cur = o.currencySymbol ?: "COL$"
            val f = o.offeredFare?.let { formatMoney(cur, it) } ?: "N/D"
            val p = o.pickupDistanceKm?.let { "~${String.format(Locale.US, "%.1f", it)}km" } ?: "sin km"
            val pTag = when (eval.passedStrictPickup) {
                true -> "OK"
                false -> "EXCEDE"
                null -> "—"
            }
            val fair = if (o.isFairPriceTag) " · Justo" else ""
            val addr = o.origin?.take(22)?.let { " · $it" } ?: ""
            "#${index + 1} $f · $p ($pTag)$fair$addr"
        }.joinToString("\n")
        profitabilityText?.text = top3Lines
        profitabilityText?.setTextColor(Color.parseColor("#CBD5E1"))

        val grossPickupStr = best.grossFarePerPickupKm?.let { "Bruto/km recogida (estimado): ${formatMoney(bestCurrency, it)}/km" }
            ?: "Sin distancia de recogida"
        val netPickupStr = best.estimatedNetPerPickupKm?.let {
            " · Neto estimado/km recogida: ${formatMoney(bestCurrency, it)}"
        } ?: ""
        val maxKmStr = best.maxProfitablePickupKm?.let {
            " · km máx rentables: ${String.format(Locale.US, "%.1f", it)}"
        } ?: ""
        confidenceText?.text = "$grossPickupStr$netPickupStr$maxKmStr · Datos parciales (sin viaje ni tiempo)"

        comparisonBannerText?.visibility = View.GONE
        ocrButton?.visibility = if (isOcrReady) View.VISIBLE else View.GONE
    }

    private fun bindEvaluation(
        eval: ProfitabilityEvaluation,
        comparison: MultiPlatformComparison?,
        isOcrReady: Boolean,
        isExpiredNow: Boolean
    ) {
        val offer = eval.offer
        val currency = offer.currencySymbol ?: "$"

        // Semáforo de 4 colores: VERDE / AMARILLO / ROJO / GRIS
        val verdictAccent = when (eval.verdict) {
            ProfitabilityVerdict.RENTABLE -> Color.parseColor("#00E676")
            ProfitabilityVerdict.REGULAR -> Color.parseColor("#FFB800")
            ProfitabilityVerdict.NO_RENTABLE -> Color.parseColor("#FF4D4F")
            ProfitabilityVerdict.DATOS_INSUFICIENTES -> Color.parseColor("#94A3B8")
        }

        val platformBg = when (offer.ridePlatform) {
            RidePlatform.UBER -> Color.parseColor("#1E293B")
            RidePlatform.INDRIVE -> Color.parseColor("#2E4600")
            RidePlatform.UNKNOWN -> Color.parseColor("#243042")
        }
        val platformFg = when (offer.ridePlatform) {
            RidePlatform.UBER -> Color.parseColor("#F8FAFC")
            RidePlatform.INDRIVE -> Color.parseColor("#C1F11D")
            RidePlatform.UNKNOWN -> Color.parseColor("#CBD5E1")
        }

        rootContainer?.background = GradientDrawable().apply {
            setColor(Color.parseColor("#F4080D14"))
            cornerRadius = dp(15).toFloat()
            setStroke(dp(2), verdictAccent)
        }

        platformBadge?.apply {
            text = offer.ridePlatform.shortLabel
            setTextColor(platformFg)
            background = GradientDrawable().apply {
                setColor(platformBg)
                cornerRadius = dp(6).toFloat()
                setStroke(dp(1), platformFg.withAlpha(110))
            }
        }

        verdictBadge?.apply {
            text = eval.verdict.labelEs
            setTextColor(Color.parseColor("#080C12"))
            background = GradientDrawable().apply {
                setColor(verdictAccent)
                cornerRadius = dp(6).toFloat()
            }
        }

        stateBadge?.apply {
            text = when {
                isExpiredNow || offer.status == OfferStatus.VENCIDA -> "VENCIDA"
                offer.status == OfferStatus.ACTUALIZADA -> "ACT."
                else -> "VIGENTE"
            }
            setTextColor(
                if (isExpiredNow || offer.status == OfferStatus.VENCIDA) Color.parseColor("#94A3B8")
                else Color.parseColor("#38BDF8")
            )
        }

        val grossStr = offer.offeredFare?.let { formatMoney(currency, it) } ?: "N/D"
        val netStr = eval.netProfit?.let { formatMoney(currency, it) } ?: "N/D"
        fareAndNetText?.text = "Tarifa $grossStr  ·  Neta $netStr"
        fareAndNetText?.setTextColor(verdictAccent)

        val pickupStr = offer.pickupDistanceKm?.let { String.format(Locale.US, "%.1f", it) } ?: "N/D"
        val tripStr = offer.tripDistanceKm?.let { String.format(Locale.US, "%.1f", it) } ?: "N/D"
        val totalStr = eval.totalDistanceKm?.let { String.format(Locale.US, "%.1f", it) } ?: "N/D"
        distancesText?.text = "Recog. ${pickupStr}km · Viaje ${tripStr}km · Total ${totalStr}km"

        val rkmStr = eval.netProfitPerKm?.let { "${formatMoney(currency, it)}/km" } ?: "—/km"
        val rhStr = eval.projectedNetHourlyRate?.let { "${formatMoney(currency, it)}/h" } ?: "—/h"
        val marginStr = eval.netMarginPercent?.let { String.format(Locale.US, "%.0f%%", it) } ?: "—"
        profitabilityText?.text = "Rkm $rkmStr  ·  Rh $rhStr  ·  M $marginStr"
        profitabilityText?.setTextColor(Color.parseColor("#E2E8F0"))

        val speedMs = eval.evaluationTimeMicros / 1000.0
        confidenceText?.text = "Confianza ${offer.confidenceLevel.labelEs} (${(offer.confidenceScore * 100).toInt()}%) · ${offer.captureSource.labelEs} · ${String.format(Locale.US, "%.1f", speedMs)} ms"

        if (comparison != null && comparison.winnerPlatform != null) {
            val isWinner = comparison.winnerPlatform == offer.ridePlatform
            comparisonBannerText?.apply {
                visibility = View.VISIBLE
                text = if (isWinner) {
                    "★ ${comparison.comparisonSummary}"
                } else {
                    "⚠ ${comparison.comparisonSummary}"
                }
                setTextColor(if (isWinner) Color.parseColor("#00E676") else Color.parseColor("#FFB800"))
                background = GradientDrawable().apply {
                    setColor(if (isWinner) Color.parseColor("#1800E676") else Color.parseColor("#18FFB800"))
                    cornerRadius = dp(8).toFloat()
                    setStroke(dp(1), if (isWinner) Color.parseColor("#00E676") else Color.parseColor("#FFB800"))
                }
            }
        } else {
            comparisonBannerText?.visibility = View.GONE
        }

        ocrButton?.visibility = if (isOcrReady) View.VISIBLE else View.GONE
    }

    private fun Int.withAlpha(alpha: Int): Int {
        return Color.argb(alpha, Color.red(this), Color.green(this), Color.blue(this))
    }

    private fun formatMoney(symbol: String, value: Double): String {
        val sign = if (value < 0) "-" else ""
        val absVal = abs(value)
        return if (absVal >= 1000.0) {
            String.format(Locale.US, "%s%s%,.0f", sign, symbol, absVal).replace(",", ".")
        } else {
            String.format(Locale.US, "%s%s%.2f", sign, symbol, absVal)
        }
    }

    private fun dp(value: Int): Int {
        return TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            value.toFloat(),
            context.resources.displayMetrics
        ).toInt()
    }
}
