package com.example.capture

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.Image
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import android.util.DisplayMetrics
import android.view.WindowManager
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

/**
 * Gestor real de MediaProjection para captura única bajo demanda.
 * - Exige autorización explícita previa mediante createScreenCaptureIntent().
 * - Registra MediaProjection.Callback (obligatorio en Android 14+ / MagicOS 8).
 * - Mantiene un listener permanente en ImageReader que drena los buffers cerrando frames antiguos,
 *   evitando leer fotogramas obsoletos acumulados en cola.
 * - Al capturar bajo demanda, usa inmediatamente un frame reciente (< 500 ms) o espera uno nuevo.
 * - NO almacena imágenes en disco ni ejecuta OCR de forma continua.
 */
class ScreenCaptureManager(
    private val context: Context,
    private val onProjectionStopped: (reason: String) -> Unit
) {
    private val captureMutex = Mutex()
    private val frameLock = Any()

    private var mediaProjection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null
    private var handlerThread: HandlerThread? = null
    private var backgroundHandler: Handler? = null

    private var latestImage: Image? = null
    private var latestFrameElapsedMs: Long = 0L
    private var pendingFreshContinuation: CancellableContinuation<Image?>? = null

    private var captureWidth: Int = 720
    private var captureHeight: Int = 1280
    private var captureDensity: Int = DisplayMetrics.DENSITY_DEFAULT

    val isActive: Boolean
        get() = mediaProjection != null && virtualDisplay != null && imageReader != null

    private val projectionCallback = object : MediaProjection.Callback() {
        override fun onStop() {
            release()
            onProjectionStopped("El sistema o el usuario revocó la sesión de MediaProjection.")
        }
    }

    /**
     * Listener permanente que conserva únicamente el último frame renderizado y cierra inmediatamente
     * el anterior para evitar fotogramas viejos en la cola del ImageReader.
     */
    private val permanentImageListener = ImageReader.OnImageAvailableListener { reader ->
        val incoming = runCatching { reader.acquireLatestImage() }.getOrNull() ?: return@OnImageAvailableListener
        val nowElapsed = SystemClock.elapsedRealtime()

        var continuationToResume: CancellableContinuation<Image?>? = null
        synchronized(frameLock) {
            val waiting = pendingFreshContinuation
            if (waiting != null && waiting.isActive) {
                pendingFreshContinuation = null
                latestImage?.close()
                latestImage = null
                latestFrameElapsedMs = nowElapsed
                continuationToResume = waiting
            } else {
                latestImage?.close()
                latestImage = incoming
                latestFrameElapsedMs = nowElapsed
            }
        }

        val target = continuationToResume
        if (target != null) {
            if (target.isActive) {
                target.resume(incoming)
            } else {
                incoming.close()
            }
        }
    }

    fun initialize(resultCode: Int, data: Intent): Result<Unit> {
        return runCatching {
            release()

            val projectionManager = context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            val projection = projectionManager.getMediaProjection(resultCode, data)
                ?: error("MediaProjectionManager devolvió null. Vuelve a autorizar la captura.")

            val thread = HandlerThread("CopilotoCaptureThread").apply { start() }
            val handler = Handler(thread.looper)
            handlerThread = thread
            backgroundHandler = handler

            // Obligatorio antes de createVirtualDisplay en Android 14+ (API 34+)
            projection.registerCallback(projectionCallback, handler)

            val metrics = resolveDisplayMetrics()
            // Escalamos a un máximo razonable (<= 1080px ancho) para OCR nítido con bajo consumo de RAM
            val scale = if (metrics.width > 1080) 1080f / metrics.width.toFloat() else 1f
            captureWidth = (metrics.width * scale).toInt().coerceAtLeast(360)
            captureHeight = (metrics.height * scale).toInt().coerceAtLeast(640)
            captureDensity = metrics.densityDpi

            // 3 buffers permiten conservar 1 frame más reciente en listener permanente sin bloquear SurfaceFlinger
            val reader = ImageReader.newInstance(
                captureWidth,
                captureHeight,
                PixelFormat.RGBA_8888,
                3
            )
            reader.setOnImageAvailableListener(permanentImageListener, handler)

            val display = projection.createVirtualDisplay(
                "CopilotoConductorOcrDisplay",
                captureWidth,
                captureHeight,
                captureDensity,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                reader.surface,
                null,
                handler
            )

            mediaProjection = projection
            imageReader = reader
            virtualDisplay = display
        }.onFailure {
            release()
        }
    }

    /**
     * Captura un único fotograma fresco bajo demanda y lo convierte en Bitmap en memoria.
     * - Si el último frame recibido tiene menos de 500 ms, se usa inmediatamente.
     * - Si es más antiguo o no hay ninguno, espera un frame nuevo.
     * - Si la pantalla permaneció totalmente estática durante la espera y existe un último frame
     *   renderizado por el listener permanente, lo usa como representación actual de pantalla.
     */
    suspend fun captureSingleFrame(timeoutMs: Long = 2500L): Result<Bitmap> = captureMutex.withLock {
        withContext(Dispatchers.IO) {
            if (!isActive) {
                return@withContext Result.failure(IllegalStateException("MediaProjection no inicializada."))
            }

            try {
                // 1. Verificar si ya tenemos un frame fresco (< 500 ms)
                val freshImmediate: Image? = synchronized(frameLock) {
                    val current = latestImage
                    val ageMs = SystemClock.elapsedRealtime() - latestFrameElapsedMs
                    if (current != null && ageMs <= FRESH_FRAME_MAX_AGE_MS) {
                        latestImage = null
                        current
                    } else {
                        null
                    }
                }

                val selectedImage: Image? = if (freshImmediate != null) {
                    freshImmediate
                } else {
                    val hasRetainedStaticFrame = synchronized(frameLock) { latestImage != null }
                    val waitBudgetMs = if (hasRetainedStaticFrame) {
                        timeoutMs.coerceAtMost(STATIC_SCREEN_FRESH_WAIT_MS)
                    } else {
                        timeoutMs
                    }

                    val newlyArrived = awaitFreshFrame(waitBudgetMs)
                    if (newlyArrived != null) {
                        newlyArrived
                    } else {
                        // Ningún píxel cambió durante la espera: el último frame drenado sigue siendo la pantalla actual
                        synchronized(frameLock) {
                            val current = latestImage
                            latestImage = null
                            current
                        }
                    }
                }

                if (selectedImage == null) {
                    return@withContext Result.failure(
                        IllegalStateException(
                            "No se recibió ningún fotograma en ${timeoutMs}ms (posible pantalla protegida con FLAG_SECURE o sesión detenida)."
                        )
                    )
                }

                val bitmap = selectedImage.use { image -> imageToBitmap(image) }
                Result.success(bitmap)
            } catch (t: Throwable) {
                Result.failure(t)
            }
        }
    }

    private suspend fun awaitFreshFrame(timeoutMs: Long): Image? = withTimeoutOrNull(timeoutMs) {
        suspendCancellableCoroutine { continuation ->
            synchronized(frameLock) {
                pendingFreshContinuation = continuation
            }
            continuation.invokeOnCancellation {
                synchronized(frameLock) {
                    if (pendingFreshContinuation === continuation) {
                        pendingFreshContinuation = null
                    }
                }
            }
        }
    }

    private fun imageToBitmap(image: Image): Bitmap {
        val plane = image.planes[0]
        val buffer = plane.buffer
        val pixelStride = plane.pixelStride
        val rowStride = plane.rowStride
        val rowPadding = rowStride - pixelStride * image.width

        val paddedWidth = image.width + rowPadding / pixelStride
        val rawBitmap = Bitmap.createBitmap(paddedWidth, image.height, Bitmap.Config.ARGB_8888)
        rawBitmap.copyPixelsFromBuffer(buffer)

        return if (paddedWidth != image.width) {
            val cropped = Bitmap.createBitmap(rawBitmap, 0, 0, image.width, image.height)
            rawBitmap.recycle()
            cropped
        } else {
            rawBitmap
        }
    }

    private data class DisplayInfo(val width: Int, val height: Int, val densityDpi: Int)

    @Suppress("DEPRECATION")
    private fun resolveDisplayMetrics(): DisplayInfo {
        val wm = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bounds = wm.currentWindowMetrics.bounds
            val dpi = context.resources.configuration.densityDpi
            DisplayInfo(bounds.width(), bounds.height(), dpi)
        } else {
            val dm = DisplayMetrics()
            wm.defaultDisplay.getRealMetrics(dm)
            DisplayInfo(dm.widthPixels, dm.heightPixels, dm.densityDpi)
        }
    }

    fun release() {
        runCatching { imageReader?.setOnImageAvailableListener(null, null) }

        val pendingToCancel: CancellableContinuation<Image?>?
        synchronized(frameLock) {
            pendingToCancel = pendingFreshContinuation
            pendingFreshContinuation = null
            runCatching { latestImage?.close() }
            latestImage = null
            latestFrameElapsedMs = 0L
        }
        if (pendingToCancel != null && pendingToCancel.isActive) {
            pendingToCancel.resume(null)
        }

        runCatching { virtualDisplay?.release() }
        runCatching { imageReader?.close() }
        runCatching { mediaProjection?.unregisterCallback(projectionCallback) }
        runCatching { mediaProjection?.stop() }
        runCatching { handlerThread?.quitSafely() }

        virtualDisplay = null
        imageReader = null
        mediaProjection = null
        backgroundHandler = null
        handlerThread = null
    }

    companion object {
        private const val FRESH_FRAME_MAX_AGE_MS = 500L
        private const val STATIC_SCREEN_FRESH_WAIT_MS = 900L
    }
}
