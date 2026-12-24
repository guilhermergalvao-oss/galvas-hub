package com.galvas.hub.system

import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.service.quicksettings.TileService
import android.view.View
import android.widget.RemoteViews
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.galvas.hub.MainActivity
import com.galvas.hub.R
import com.galvas.hub.data.Store
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/** Intents para abrir o app já numa aba ou já ouvindo. */
object Launch {
    const val EXTRA_LISTEN = "listen"
    const val EXTRA_TAB = "tab"

    /** Abre o assistente com o rosto por cima do app atual, já ouvindo. */
    fun listen(ctx: Context) = Intent(ctx, com.galvas.hub.AssistActivity::class.java)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    fun tab(ctx: Context, tab: Int) = Intent(ctx, MainActivity::class.java)
        .putExtra(EXTRA_TAB, tab)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)

    private const val PI_FLAGS = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    fun listenPi(ctx: Context): PendingIntent = PendingIntent.getActivity(ctx, 101, listen(ctx), PI_FLAGS)
    fun tabPi(ctx: Context, tab: Int): PendingIntent = PendingIntent.getActivity(ctx, 200 + tab, tab(ctx, tab), PI_FLAGS)
}

// ===================== Widget da tela inicial =====================

class HubWidget : AppWidgetProvider() {

    override fun onUpdate(ctx: Context, mgr: AppWidgetManager, ids: IntArray) {
        ids.forEach { mgr.updateAppWidget(it, build(ctx)) }
    }

    override fun onReceive(ctx: Context, intent: Intent) {
        super.onReceive(ctx, intent)
        if (intent.action == ACTION_PLAY) MediaHub.togglePlay(ctx)
    }

    companion object {
        const val ACTION_PLAY = "com.galvas.hub.WIDGET_PLAY_PAUSE"

        /** Chame sempre que algo mudar (tarefa, hábito, passos). */
        fun updateAll(ctx: Context) {
            val mgr = AppWidgetManager.getInstance(ctx)
            val ids = mgr.getAppWidgetIds(ComponentName(ctx, HubWidget::class.java))
            if (ids.isNotEmpty()) {
                val views = build(ctx)
                ids.forEach { mgr.updateAppWidget(it, views) }
            }
        }

        private fun build(ctx: Context): RemoteViews {
            val store = Store(ctx)
            val today = LocalDate.now().toEpochDay()
            val tasks = store.loadTasks()
            val habits = store.loadHabits()
            val steps = if (store.getLong("stepDay", -1) == today) store.getLong("stepLast", 0) else 0L
            val pending = tasks.filter { !it.done }
            val habitsDone = habits.count { it.doneOn(today) }
            val streak = habits.maxOfOrNull { it.streak(today) } ?: 0

            return RemoteViews(ctx.packageName, R.layout.widget_hub).apply {
                setTextViewText(R.id.w_steps, "%,d".format(steps).replace(',', '.'))
                setProgressBar(R.id.w_steps_bar, 100, ((steps * 100) / 10_000).toInt().coerceIn(0, 100), false)
                setTextViewText(R.id.w_tasks, pending.size.toString())
                setTextViewText(R.id.w_next, pending.firstOrNull()?.text ?: "Tudo feito ✓")
                setTextViewText(R.id.w_habits, if (habits.isEmpty()) "—" else "$habitsDone/${habits.size}")
                setTextViewText(R.id.w_streak, "🔥 $streak")
                setViewVisibility(R.id.w_streak, if (streak > 0) View.VISIBLE else View.GONE)

                setOnClickPendingIntent(R.id.w_root, Launch.tabPi(ctx, 0))
                setOnClickPendingIntent(R.id.w_tasks_box, Launch.tabPi(ctx, 2))
                setOnClickPendingIntent(R.id.w_habits_box, Launch.tabPi(ctx, 3))
                setOnClickPendingIntent(R.id.w_mic, Launch.listenPi(ctx))
                setOnClickPendingIntent(
                    R.id.w_play,
                    PendingIntent.getBroadcast(
                        ctx, 300, Intent(ctx, HubWidget::class.java).setAction(ACTION_PLAY),
                        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                    ),
                )
            }
        }
    }
}

// ===================== Bloco nas configurações rápidas =====================

/** Bloco "Falar com o Hub" que aparece ao puxar a barra de notificações. */
class ListenTile : TileService() {
    @SuppressLint("StartActivityAndCollapseDeprecated")
    override fun onClick() {
        super.onClick()
        if (Build.VERSION.SDK_INT >= 34) {
            startActivityAndCollapse(Launch.listenPi(this))
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(Launch.listen(this))
        }
    }
}

// ===================== Lembrete diário de hábitos =====================

object Reminders {
    private const val CHANNEL = "habitos"
    private const val NOTIF_ID = 77

    fun enabled(s: Store) = s.getBool("remOn", true)
    fun hour(s: Store) = s.getLong("remH", 20).toInt()
    fun minute(s: Store) = s.getLong("remM", 0).toInt()

    private fun pi(ctx: Context) = PendingIntent.getBroadcast(
        ctx, 400, Intent(ctx, ReminderReceiver::class.java).setAction(ReminderReceiver.ACTION_FIRE),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    /** Agenda o próximo lembrete (aproximado, para gastar pouca bateria). */
    fun schedule(ctx: Context) {
        val s = Store(ctx)
        val am = ctx.getSystemService(AlarmManager::class.java) ?: return
        am.cancel(pi(ctx))
        if (!enabled(s)) return
        var at = LocalDateTime.now().withHour(hour(s)).withMinute(minute(s)).withSecond(0).withNano(0)
        if (!at.isAfter(LocalDateTime.now())) at = at.plusDays(1)
        val ms = at.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, ms, pi(ctx))
    }

    @SuppressLint("MissingPermission")
    fun notifyIfPending(ctx: Context) {
        val s = Store(ctx)
        val today = LocalDate.now().toEpochDay()
        val habits = s.loadHabits()
        val missing = habits.filter { !it.doneOn(today) }
        if (missing.isEmpty()) return

        val nm = ctx.getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26 && nm != null) {
            nm.createNotificationChannel(NotificationChannel(CHANNEL, "Lembrete de hábitos", NotificationManager.IMPORTANCE_DEFAULT))
        }
        val best = habits.maxOfOrNull { it.streak(today) } ?: 0
        val title = if (missing.size == 1) "Falta 1 hábito hoje" else "Faltam ${missing.size} hábitos hoje"
        val text = (if (best > 0) "Não quebre sua sequência de $best dias! " else "") +
            missing.joinToString(", ") { it.name }

        val n = NotificationCompat.Builder(ctx, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_hub)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setColor(0xFFFF3B6B.toInt())
            .setContentIntent(Launch.tabPi(ctx, 3))
            .setAutoCancel(true)
            .build()
        try {
            if (NotificationManagerCompat.from(ctx).areNotificationsEnabled()) {
                NotificationManagerCompat.from(ctx).notify(NOTIF_ID, n)
            }
        } catch (_: SecurityException) {
        }
    }
}

class ReminderReceiver : BroadcastReceiver() {
    companion object { const val ACTION_FIRE = "com.galvas.hub.REMINDER" }

    override fun onReceive(ctx: Context, intent: Intent) {
        if (intent.action == ACTION_FIRE) {
            Reminders.notifyIfPending(ctx)
            HubWidget.updateAll(ctx)
        }
        // Depois de disparar, ou quando o celular liga, agenda o próximo
        Reminders.schedule(ctx)
        if (intent.action == Intent.ACTION_BOOT_COMPLETED) { Backup.schedule(ctx); Challenges.schedule(ctx) }
        if (intent.action == Intent.ACTION_BOOT_COMPLETED) Turbo.sync(ctx)
        // Celular ligou: volta a ficar pronto para abrir no notebook
        if (intent.action == Intent.ACTION_BOOT_COMPLETED && DesktopLink.enabled(ctx)) {
            runCatching { DesktopLink.setEnabled(ctx, true) }
        }
    }
}
