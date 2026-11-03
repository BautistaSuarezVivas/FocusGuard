package com.personal.focusguard.service

import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.provider.AlarmClock
import android.provider.Settings
import android.telecom.TelecomManager

/**
 * Apps que el modo mañana nunca bloquea ni cuenta: el inicio (launcher), el teléfono y las
 * emergencias, el reloj (para que una alarma nunca quede bloqueada) y FocusGuard. Se detectan
 * con las apps predeterminadas del teléfono, sin lista fija de nombres.
 */
class EssentialApps(private val context: Context) {

    private var cached: Set<String> = emptySet()
    private var cachedNeutral: Set<String> = emptySet()
    private var refreshedAt = 0L

    fun get(): Set<String> {
        refreshIfNeeded()
        return cached
    }

    /**
     * Ajustes del teléfono (cada fabricante puede usar otro paquete): no cuentan para el límite de
     * pantalla del modo mañana ni se bloquean al agotarlo.
     */
    fun neutral(): Set<String> {
        refreshIfNeeded()
        return cachedNeutral
    }

    private fun refreshIfNeeded() {
        val now = SystemClock.elapsedRealtime()
        if (cached.isEmpty() || now - refreshedAt > REFRESH_MS) {
            cached = compute()
            cachedNeutral = handlers(Intent(Settings.ACTION_SETTINGS)) + SETTINGS_PACKAGES
            refreshedAt = now
        }
    }

    private fun handlers(intent: Intent): Set<String> = runCatching {
        @Suppress("DEPRECATION")
        context.packageManager.queryIntentActivities(intent, 0).map { it.activityInfo.packageName }.toSet()
    }.getOrDefault(emptySet())

    private fun compute(): Set<String> {
        val set = mutableSetOf(context.packageName)
        set += handlers(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME))
        set += handlers(Intent(AlarmClock.ACTION_SHOW_ALARMS))
        runCatching { context.getSystemService(TelecomManager::class.java)?.defaultDialerPackage }.getOrNull()?.let { set += it }
        set += EMERGENCY_PACKAGES
        return set
    }

    companion object {
        private const val REFRESH_MS = 5 * 60_000L
        private val EMERGENCY_PACKAGES = setOf(
            "com.android.phone",
            "com.android.server.telecom",
            "com.android.emergency",
            "com.google.android.apps.safetyhub",
        )
        private val SETTINGS_PACKAGES = setOf(
            "com.android.settings",
            "com.google.android.settings.intelligence",
        )
    }
}
