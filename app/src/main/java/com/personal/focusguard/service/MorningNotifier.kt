package com.personal.focusguard.service

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import com.personal.focusguard.R
import com.personal.focusguard.domain.morning.MorningStatus
import com.personal.focusguard.ui.MainActivity
import com.personal.focusguard.util.Format

/**
 * Notificación fija y silenciosa mientras el modo mañana está activo, con una barra que muestra
 * el tiempo de pantalla que queda (o, sin límite de pantalla, lo que falta para que termine).
 * Solo se publica si el usuario la activó y otorgó el permiso de notificaciones.
 */
class MorningNotifier(private val context: Context) {

    private val manager = context.getSystemService(NotificationManager::class.java)
    private var lastKey: String? = null

    fun canPost(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    /** Publica, actualiza o quita la notificación según [status] (null = modo mañana inactivo). */
    fun update(status: MorningStatus?, enabled: Boolean, now: Long) {
        if (status == null || !enabled || !canPost()) {
            cancel()
            return
        }
        val content = describe(status, now)
        // Evita republicar si nada visible cambió (texto y barra con resolución de 1 %).
        val key = "${content.title}|${content.text}|${content.progress}"
        if (key == lastKey) return
        lastKey = key
        ensureChannel()
        val open = PendingIntent.getActivity(
            context, 0,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(content.title)
            .setContentText(content.text)
            .setProgress(PROGRESS_MAX, content.progress, false)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setShowWhen(false)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(open)
            .build()
        runCatching { manager.notify(NOTIFICATION_ID, notification) }
    }

    fun cancel() {
        if (lastKey == null) return
        lastKey = null
        runCatching { manager.cancel(NOTIFICATION_ID) }
    }

    private data class Content(val title: String, val text: String, val progress: Int)

    private fun describe(s: MorningStatus, now: Long): Content {
        val until = "hasta ${Format.moment(s.window.end, now)}"
        val remaining = s.remainingMs
        val limit = s.limitMs
        return if (remaining != null && limit != null && limit > 0) {
            if (s.exhausted) {
                Content("Modo mañana: pantalla agotada", "Solo apps privilegiadas · $until", 0)
            } else {
                Content(
                    "Modo mañana · quedan ${remainingText(remaining)} de pantalla",
                    "${Format.duration(s.usedMs)} usados de ${Format.duration(limit)} · $until",
                    (remaining * PROGRESS_MAX / limit).toInt(),
                )
            }
        } else {
            val total = (s.window.end - s.window.start).coerceAtLeast(1)
            val left = (s.window.end - now).coerceIn(0, total)
            Content("Modo mañana activo", "Termina en ${Format.duration(left)} · $until", (left * PROGRESS_MAX / total).toInt())
        }
    }

    /**
     * Lo que queda se redondea hacia arriba ("quedan 4 min") y lo usado hacia abajo ("1 min
     * usados"), así ambos suman el límite y nunca se anuncia menos tiempo del real.
     */
    private fun remainingText(ms: Long): String =
        if (ms >= 60_000) "${(ms + 59_999) / 60_000} min" else "${(ms + 999) / 1000} s"

    private fun ensureChannel() {
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return
        val channel = NotificationChannel(CHANNEL_ID, "Modo mañana", NotificationManager.IMPORTANCE_LOW).apply {
            description = "Tiempo restante mientras el modo mañana está activo."
            setShowBadge(false)
        }
        manager.createNotificationChannel(channel)
    }

    companion object {
        private const val CHANNEL_ID = "morning_progress"
        private const val NOTIFICATION_ID = 1001
        private const val PROGRESS_MAX = 100
    }
}
