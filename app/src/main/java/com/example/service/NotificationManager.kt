package com.example.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager as SystemNotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.R

/**
 * Gestor dedicado de notificaciones visibles y transparentes del servicio en primer plano.
 * Cumple los requisitos de Android 13/14+ y MagicOS 8 sin ocultar nunca la captura al usuario.
 */
class NotificationManager(private val context: Context) {

    private val systemManager: SystemNotificationManager
        get() = context.getSystemService(Context.NOTIFICATION_SERVICE) as SystemNotificationManager

    fun ensureChannelCreated() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                context.getString(R.string.notification_channel_name),
                SystemNotificationManager.IMPORTANCE_LOW
            ).apply {
                description = context.getString(R.string.notification_channel_description)
                setShowBadge(false)
            }
            systemManager.createNotificationChannel(channel)
        }
    }

    fun buildActiveReaderNotification(isOcrReady: Boolean): Notification {
        ensureChannelCreated()

        val openAppIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentPendingIntent = PendingIntent.getActivity(
            context,
            100,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = Intent(context, CaptureService::class.java).apply {
            action = CaptureService.ACTION_STOP
        }
        val stopPendingIntent = PendingIntent.getService(
            context,
            101,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(context.getString(R.string.notification_title_active))
            .setContentText(
                if (isOcrReady) {
                    context.getString(R.string.notification_text_full_mode)
                } else {
                    context.getString(R.string.notification_text_accessibility_only)
                }
            )
            .setContentIntent(contentPendingIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .addAction(0, context.getString(R.string.notification_action_stop), stopPendingIntent)

        if (isOcrReady) {
            val ocrIntent = Intent(context, CaptureService::class.java).apply {
                action = CaptureService.ACTION_CAPTURE_OCR_ONCE
            }
            val ocrPendingIntent = PendingIntent.getService(
                context,
                102,
                ocrIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            builder.addAction(0, context.getString(R.string.notification_action_ocr_once), ocrPendingIntent)
        }

        return builder.build()
    }

    fun updateActiveNotification(isOcrReady: Boolean) {
        systemManager.notify(FOREGROUND_NOTIFICATION_ID, buildActiveReaderNotification(isOcrReady))
    }

    companion object {
        const val CHANNEL_ID = "copiloto_capture_channel"
        const val FOREGROUND_NOTIFICATION_ID = 7001
    }
}
