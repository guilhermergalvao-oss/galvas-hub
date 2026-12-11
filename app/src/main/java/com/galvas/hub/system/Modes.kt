package com.galvas.hub.system

import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.provider.Settings

/** Modos rápidos do celular: Som, Vibrar, Silencioso e Foco (Não perturbe). */
object Modes {
    const val NORMAL = 0
    const val VIBRATE = 1
    const val SILENT = 2
    const val FOCUS = 3

    val names = mapOf(NORMAL to "Som", VIBRATE to "Vibrar", SILENT to "Silencioso", FOCUS to "Foco")

    private fun nm(ctx: Context) = ctx.getSystemService(NotificationManager::class.java)
    private fun am(ctx: Context) = ctx.getSystemService(AudioManager::class.java)

    /** Silencioso e Foco precisam da permissão "Não perturbe". */
    fun hasAccess(ctx: Context) = nm(ctx)?.isNotificationPolicyAccessGranted == true

    fun openAccess(ctx: Context) {
        ctx.startActivity(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    fun current(ctx: Context): Int {
        val filter = nm(ctx)?.currentInterruptionFilter ?: NotificationManager.INTERRUPTION_FILTER_ALL
        if (filter == NotificationManager.INTERRUPTION_FILTER_PRIORITY || filter == NotificationManager.INTERRUPTION_FILTER_ALARMS) return FOCUS
        return when (am(ctx)?.ringerMode) {
            AudioManager.RINGER_MODE_SILENT -> SILENT
            AudioManager.RINGER_MODE_VIBRATE -> VIBRATE
            else -> if (filter == NotificationManager.INTERRUPTION_FILTER_NONE) SILENT else NORMAL
        }
    }

    /** Devolve false se faltar a permissão (aí é só chamar [openAccess]). */
    fun set(ctx: Context, mode: Int): Boolean = try {
        val nm = nm(ctx)
        val am = am(ctx)
        val access = hasAccess(ctx)
        when (mode) {
            NORMAL -> {
                if (access) nm?.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_ALL)
                am?.ringerMode = AudioManager.RINGER_MODE_NORMAL
                true
            }
            VIBRATE -> {
                if (access) nm?.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_ALL)
                am?.ringerMode = AudioManager.RINGER_MODE_VIBRATE
                true
            }
            SILENT -> if (!access) false else {
                nm?.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_ALL)
                am?.ringerMode = AudioManager.RINGER_MODE_SILENT
                true
            }
            FOCUS -> if (!access) false else {
                // só passam chamadas/mensagens favoritas e alarmes (configurável no "Não perturbe" do celular)
                nm?.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_PRIORITY)
                true
            }
            else -> false
        }
    } catch (e: SecurityException) {
        false
    }
}
