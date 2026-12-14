package com.galvas.hub.system

import android.Manifest
import android.app.AlarmManager
import android.content.ActivityNotFoundException
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.AlarmClock
import android.provider.CalendarContract
import androidx.core.content.ContextCompat
import java.util.Calendar

// ===================== Agenda (calendário do celular) =====================

data class CalEvent(
    val id: Long,
    val title: String,
    val begin: Long,
    val end: Long,
    val allDay: Boolean,
    val location: String,
    val color: Int,
)

object Agenda {
    fun hasPermission(ctx: Context) =
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED

    /** Compromissos de hoje até [days] dias para frente, em ordem. */
    fun load(ctx: Context, days: Int = 7): List<CalEvent> {
        if (!hasPermission(ctx)) return emptyList()
        val start = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val end = start + days * 24L * 60 * 60 * 1000

        val uri = CalendarContract.Instances.CONTENT_URI.buildUpon().also {
            ContentUris.appendId(it, start)
            ContentUris.appendId(it, end)
        }.build()
        val cols = arrayOf(
            CalendarContract.Instances.EVENT_ID,
            CalendarContract.Instances.TITLE,
            CalendarContract.Instances.BEGIN,
            CalendarContract.Instances.END,
            CalendarContract.Instances.ALL_DAY,
            CalendarContract.Instances.EVENT_LOCATION,
            CalendarContract.Instances.DISPLAY_COLOR,
        )
        val out = mutableListOf<CalEvent>()
        try {
            ctx.contentResolver.query(uri, cols, null, null, "${CalendarContract.Instances.BEGIN} ASC")?.use { c ->
                while (c.moveToNext()) {
                    out += CalEvent(
                        id = c.getLong(0),
                        title = c.getString(1) ?: "(sem título)",
                        begin = c.getLong(2),
                        end = c.getLong(3),
                        allDay = c.getInt(4) == 1,
                        location = c.getString(5) ?: "",
                        color = c.getInt(6),
                    )
                }
            }
        } catch (e: SecurityException) {
            return emptyList()
        }
        val now = System.currentTimeMillis()
        return out.filter { it.end >= now || it.allDay }
    }

    /** Abre o app de calendário já com o novo compromisso preenchido. */
    fun add(ctx: Context, title: String = "", beginMs: Long? = null): Boolean {
        val i = Intent(Intent.ACTION_INSERT, CalendarContract.Events.CONTENT_URI)
            .putExtra(CalendarContract.Events.TITLE, title)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (beginMs != null) {
            i.putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, beginMs)
            i.putExtra(CalendarContract.EXTRA_EVENT_END_TIME, beginMs + 60 * 60 * 1000)
        }
        return try { ctx.startActivity(i); true } catch (e: ActivityNotFoundException) { false }
    }

    fun canDelete(ctx: Context) =
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.WRITE_CALENDAR) == PackageManager.PERMISSION_GRANTED

    /** Apaga o compromisso do calendário (se for repetido, apaga a série inteira). */
    fun delete(ctx: Context, e: CalEvent): Boolean = try {
        ctx.contentResolver.delete(ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, e.id), null, null) > 0
    } catch (ex: Exception) {
        false
    }

    fun open(ctx: Context, e: CalEvent) {
        val i = Intent(Intent.ACTION_VIEW, ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, e.id))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try { ctx.startActivity(i) } catch (_: ActivityNotFoundException) {}
    }
}

// ===================== Alarmes e timer (app Relógio) =====================

object Alarms {
    /** Cria o alarme direto no app Relógio, sem abrir a tela dele. */
    fun setAlarm(ctx: Context, hour: Int, minute: Int, label: String = "Galvas Hub"): Boolean {
        val i = Intent(AlarmClock.ACTION_SET_ALARM)
            .putExtra(AlarmClock.EXTRA_HOUR, hour)
            .putExtra(AlarmClock.EXTRA_MINUTES, minute)
            .putExtra(AlarmClock.EXTRA_MESSAGE, label)
            .putExtra(AlarmClock.EXTRA_SKIP_UI, true)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try { ctx.startActivity(i); true } catch (e: ActivityNotFoundException) { false }
    }

    fun setTimer(ctx: Context, seconds: Int, label: String = "Timer"): Boolean {
        val i = Intent(AlarmClock.ACTION_SET_TIMER)
            .putExtra(AlarmClock.EXTRA_LENGTH, seconds)
            .putExtra(AlarmClock.EXTRA_MESSAGE, label)
            .putExtra(AlarmClock.EXTRA_SKIP_UI, true)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try { ctx.startActivity(i); true } catch (e: ActivityNotFoundException) { false }
    }

    fun openAlarms(ctx: Context) {
        try {
            ctx.startActivity(Intent(AlarmClock.ACTION_SHOW_ALARMS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: ActivityNotFoundException) {}
    }

    /** Horário (ms) do próximo alarme ligado no celular, ou null. */
    fun next(ctx: Context): Long? =
        ctx.getSystemService(AlarmManager::class.java)?.nextAlarmClock?.triggerTime
}
