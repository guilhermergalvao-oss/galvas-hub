package com.galvas.hub.system

import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Base64
import androidx.core.app.NotificationCompat
import com.galvas.hub.AssistActivity
import com.galvas.hub.R
import com.galvas.hub.data.Habit
import com.galvas.hub.data.Store
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

private fun notifyChannel(ctx: Context, id: String, name: String) {
    if (Build.VERSION.SDK_INT >= 26) ctx.getSystemService(NotificationManager::class.java)
        ?.createNotificationChannel(NotificationChannel(id, name, NotificationManager.IMPORTANCE_DEFAULT))
}

@SuppressLint("MissingPermission")
private fun notify(ctx: Context, channel: String, id: Int, title: String, text: String, tab: Int) {
    notifyChannel(ctx, channel, if (channel == "foco") "Modo foco" else "Galvas Hub")
    val open = PendingIntent.getActivity(ctx, id, Launch.tab(ctx, tab), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    val n = NotificationCompat.Builder(ctx, channel).setSmallIcon(R.drawable.ic_stat_hub)
        .setContentTitle(title).setContentText(text).setStyle(NotificationCompat.BigTextStyle().bigText(text))
        .setContentIntent(open).setAutoCancel(true).build()
    runCatching { ctx.getSystemService(NotificationManager::class.java)?.notify(id, n) }
}

// =====================================================================
//  MODO FOCO: timer de estudo que silencia o celular e conta na sequência
// =====================================================================
object Focus {
    const val HABIT_NAME = "Foco"
    const val TAB = 17

    /** Redes sociais que somem da barra lateral durante o foco. */
    private val SOCIAL = listOf(
        "com.instagram.android", "com.zhiliaoapp.musically", "com.ss.android.ugc.trill", "com.facebook.katana",
        "com.facebook.orca", "com.twitter.android", "com.snapchat.android", "com.kwai.video", "com.google.android.youtube",
        "com.pinterest", "com.reddit.frontpage", "com.discord", "tv.twitch.android.app",
    )
    fun isSocial(pkg: String) = pkg in SOCIAL

    fun endAt(ctx: Context) = Store(ctx).getLong("focusEnd", 0)
    fun minutes(ctx: Context) = Store(ctx).getLong("focusMin", 25).toInt()
    fun isActive(ctx: Context) = endAt(ctx) > System.currentTimeMillis()

    private fun pi(ctx: Context) = PendingIntent.getBroadcast(
        ctx, 410, Intent(ctx, RoutineReceiver::class.java).setAction(RoutineReceiver.FOCUS_DONE),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    /** Começa o foco. Devolve false se faltar a permissão de "Não perturbe" (o timer roda mesmo assim). */
    fun start(ctx: Context, minutes: Int): Boolean {
        val s = Store(ctx)
        val end = System.currentTimeMillis() + minutes * 60_000L
        s.putLong("focusEnd", end); s.putLong("focusMin", minutes.toLong())
        s.putLong("focusPrevMode", Modes.current(ctx).toLong())
        val silenced = Modes.set(ctx, Modes.FOCUS)
        ctx.getSystemService(AlarmManager::class.java)?.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, end, pi(ctx))
        return silenced
    }

    /** Para antes da hora: não conta na sequência. */
    fun cancel(ctx: Context) {
        val s = Store(ctx)
        s.putLong("focusEnd", 0)
        ctx.getSystemService(AlarmManager::class.java)?.cancel(pi(ctx))
        restoreMode(ctx)
    }

    private fun restoreMode(ctx: Context) {
        val prev = Store(ctx).getLong("focusPrevMode", Modes.NORMAL.toLong()).toInt()
        Modes.set(ctx, if (prev == Modes.FOCUS) Modes.NORMAL else prev)
    }

    /** Chamado quando o tempo acaba: devolve o som, registra a sessão e marca o hábito "Foco". */
    fun finish(ctx: Context) {
        val s = Store(ctx)
        if (s.getLong("focusEnd", 0) == 0L) return
        val min = minutes(ctx)
        s.putLong("focusEnd", 0)
        restoreMode(ctx)
        // histórico de sessões
        val log = JSONArray(s.getString("focusLog", "[]"))
        log.put(JSONObject().put("day", LocalDate.now().toEpochDay()).put("min", min).put("t", System.currentTimeMillis()))
        s.putString("focusLog", log.toString())
        // conta na sequência: check-in no hábito "Foco" (cria se não existir)
        val today = LocalDate.now().toEpochDay()
        val habits = s.loadHabits().toMutableList()
        var i = habits.indexOfFirst { it.name.equals(HABIT_NAME, true) }
        if (i < 0) {
            habits.add(Habit(System.currentTimeMillis(), HABIT_NAME, 0xFF7B61FF, emptySet(), "school", created = today))
            i = habits.lastIndex
        }
        val h = habits[i]
        val now = java.time.LocalTime.now()
        habits[i] = h.copy(
            days = h.days + today,
            counts = h.counts + (today to h.countOn(today) + 1),
            times = h.times + (today to now.hour * 60 + now.minute),
        )
        s.saveHabits(habits)
        DesktopLink.dataVersion++
        HubWidget.updateAll(ctx)
        notify(ctx, "foco", 411, "Foco concluído! 🔥", "$min minutos de estudo. Marquei no seu hábito \"$HABIT_NAME\". Hora de uma pausa.", TAB)
    }

    /** Sessões de hoje e minutos totais de hoje. */
    fun today(ctx: Context): Pair<Int, Int> {
        val log = JSONArray(Store(ctx).getString("focusLog", "[]"))
        val d = LocalDate.now().toEpochDay()
        var n = 0; var m = 0
        for (k in 0 until log.length()) log.getJSONObject(k).let { if (it.getLong("day") == d) { n++; m += it.getInt("min") } }
        return n to m
    }
}

// =====================================================================
//  GASTOS: "gastei 15 reais no lanche"
// =====================================================================
data class Expense(val id: Long, val time: Long, val amount: Double, val desc: String, val cat: String)

object Expenses {
    val CATS = linkedMapOf(
        "Alimentação" to listOf("lanche", "comida", "almoço", "almoco", "janta", "jantar", "café", "cafe", "mercado", "ifood", "pizza",
            "hamburguer", "hambúrguer", "padaria", "restaurante", "açaí", "acai", "refri", "sorvete", "salgado", "marmita", "bebida"),
        "Transporte" to listOf("uber", "ônibus", "onibus", "gasolina", "combustível", "combustivel", "moto", "passagem", "99", "estacionamento", "mecânico", "mecanico"),
        "Escola" to listOf("senai", "curso", "escola", "livro", "apostila", "xerox", "caderno", "material", "faculdade"),
        "Lazer" to listOf("jogo", "game", "cinema", "festa", "rolê", "role", "show", "skin", "steam", "netflix", "spotify", "assinatura"),
        "Roupas" to listOf("roupa", "camisa", "camiseta", "tênis", "tenis", "calça", "calca", "boné", "bone", "jaqueta", "moletom"),
        "Casa" to listOf("conta", "luz", "água", "agua", "internet", "aluguel", "gás", "gas", "celular", "recarga", "crédito", "credito"),
        "Saúde" to listOf("farmácia", "farmacia", "remédio", "remedio", "médico", "medico", "dentista", "academia"),
    )

    fun categorize(desc: String): String {
        val d = desc.lowercase()
        return CATS.entries.firstOrNull { (_, words) -> words.any { w -> Regex("(^|\\W)${Regex.escape(w)}(\\W|$)").containsMatchIn(d) } }?.key ?: "Outros"
    }

    fun load(ctx: Context): List<Expense> {
        val a = JSONArray(Store(ctx).getString("expenses", "[]"))
        return (0 until a.length()).map { a.getJSONObject(it).let { o -> Expense(o.getLong("id"), o.getLong("t"), o.getDouble("v"), o.optString("d"), o.optString("c", "Outros")) } }
    }

    fun save(ctx: Context, list: List<Expense>) = Store(ctx).putString("expenses", JSONArray().apply {
        list.forEach { put(JSONObject().put("id", it.id).put("t", it.time).put("v", it.amount).put("d", it.desc).put("c", it.cat)) }
    }.toString())

    fun add(ctx: Context, amount: Double, desc: String): Expense {
        val e = Expense(System.currentTimeMillis(), System.currentTimeMillis(), amount, desc.trim().replaceFirstChar { it.uppercase() }, categorize(desc))
        save(ctx, load(ctx) + e)
        DesktopLink.dataVersion++
        return e
    }

    fun monthOf(e: Expense) = java.time.Instant.ofEpochMilli(e.time).atZone(ZoneId.systemDefault()).toLocalDate().withDayOfMonth(1)
    fun monthTotal(list: List<Expense>, month: LocalDate) = list.filter { monthOf(it) == month }.sumOf { it.amount }

    /** Entende "gastei 15 reais no lanche", "paguei 32,50 de uber", "gastei 8 com xerox". */
    fun parse(text: String): Pair<Double, String>? {
        val m = Regex("(\\d+(?:[.,]\\d{1,2})?)").find(text) ?: return null
        var v = m.value.replace(',', '.').toDoubleOrNull() ?: return null
        // "15 reais e 50 centavos"
        Regex("(\\d+)\\s*(?:reais|real)\\s*e\\s*(\\d{1,2})\\s*centavos").find(text.lowercase())?.let { r ->
            v = r.groupValues[1].toInt() + r.groupValues[2].toInt() / 100.0
        }
        var desc = text.substring(m.range.last + 1)
            .replace(Regex("^\\s*(reais|real|r\\$|conto|contos|pila)?\\s*(e\\s*\\d{1,2}\\s*centavos)?", RegexOption.IGNORE_CASE), "")
            .replace(Regex("^\\s*(no|na|nos|nas|em|com|de|do|da|pra|para|pro|num|numa)\\s+", RegexOption.IGNORE_CASE), "")
            .trim().trimEnd('.', '!')
        if (desc.isBlank()) desc = "Gasto"
        return v to desc
    }
}

// =====================================================================
//  RESUMO DA MANHÃ: ao desbloquear de manhã, a IA fala o resumo do dia
// =====================================================================
object Briefing {
    fun enabled(s: Store) = s.getBool("briefOn", true)
    fun startHour(s: Store) = s.getLong("briefFrom", 5).toInt()
    fun endHour(s: Store) = s.getLong("briefTo", 11).toInt()

    /** Desbloqueou o celular: se for de manhã e ainda não falou hoje, abre o assistente falando o resumo. */
    fun onUnlock(ctx: Context) {
        val s = Store(ctx)
        if (!enabled(s)) return
        val h = LocalDateTime.now().hour
        if (h < startHour(s) || h >= endHour(s)) return
        val today = LocalDate.now().toEpochDay()
        if (s.getLong("briefDay", -1) == today) return
        s.putLong("briefDay", today)
        runCatching {
            ctx.startActivity(Intent(ctx, AssistActivity::class.java).putExtra("briefing", true)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP))
        }
    }

    /** Monta o texto falado (uns 20 segundos). */
    fun text(ctx: Context, vm: com.galvas.hub.data.HubViewModel): String {
        val s = Store(ctx)
        val now = LocalDateTime.now()
        val saud = when (now.hour) { in 5..11 -> "Bom dia"; in 12..17 -> "Boa tarde"; else -> "Boa noite" }
        val parts = mutableListOf<String>()
        parts += "$saud, ${com.galvas.hub.ui.theme.OWNER}! Hoje é ${now.format(java.time.format.DateTimeFormatter.ofPattern("EEEE, d 'de' MMMM", java.util.Locale("pt", "BR")))}."
        vm.weather.value?.let { w ->
            parts += "Em ${w.city} faz ${w.temp} graus, máxima de ${w.max}" + if (w.rainChance >= 40) ", com ${w.rainChance}% de chance de chuva. Leva o guarda-chuva." else "."
        }
        val today = LocalDate.now()
        val evs = vm.events.filter { java.time.Instant.ofEpochMilli(it.begin).atZone(ZoneId.systemDefault()).toLocalDate() == today }
        parts += if (evs.isEmpty()) "Sua agenda está livre hoje."
        else "Na agenda: " + evs.take(3).joinToString("; ") { e ->
            (if (e.allDay) "" else java.time.Instant.ofEpochMilli(e.begin).atZone(ZoneId.systemDefault()).toLocalTime()
                .format(java.time.format.DateTimeFormatter.ofPattern("H:mm")) + ", ") + e.title
        } + "."
        val pend = vm.tasks.filter { !it.done }
        if (pend.isNotEmpty()) parts += "Você tem ${pend.size} tarefa${if (pend.size > 1) "s" else ""}, começando por ${pend.first().text}."
        val best = vm.bestStreak()
        parts += if (best > 0) "Sua sequência está em $best dia${if (best > 1) "s" else ""}. Não deixa quebrar!" else "Bora começar uma sequência nova hoje."
        val month = Expenses.monthTotal(Expenses.load(ctx), today.withDayOfMonth(1))
        if (month > 0) parts += "Este mês você já gastou ${"%.0f".format(month)} reais."
        return parts.joinToString(" ")
    }
}

// =====================================================================
//  BACKUP AUTOMÁTICO: todo dia salva um arquivo nos Downloads (e no GitHub, se ligado)
// =====================================================================
object Backup {
    const val FILE = "galvas-hub-backup.json"
    fun ghToken(s: Store) = s.getString("bkGhToken", "")
    fun ghRepo(s: Store) = s.getString("bkGhRepo", "galvas-hub-backup").ifBlank { "galvas-hub-backup" }
    fun ghUser(s: Store) = s.getString("bkGhUser", "guilhermergalvao-oss").ifBlank { "guilhermergalvao-oss" }
    fun lastOk(s: Store) = s.getLong("bkLast", 0)
    fun lastMsg(s: Store) = s.getString("bkMsg", "")

    private fun pi(ctx: Context) = PendingIntent.getBroadcast(
        ctx, 420, Intent(ctx, RoutineReceiver::class.java).setAction(RoutineReceiver.BACKUP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    /** Agenda o backup de todo dia (por volta das 3h da manhã, gastando pouca bateria). */
    fun schedule(ctx: Context) {
        val am = ctx.getSystemService(AlarmManager::class.java) ?: return
        var at = LocalDateTime.now().withHour(3).withMinute(0).withSecond(0)
        if (!at.isAfter(LocalDateTime.now())) at = at.plusDays(1)
        am.setInexactRepeating(AlarmManager.RTC_WAKEUP, at.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(),
            AlarmManager.INTERVAL_DAY, pi(ctx))
    }

    /** Faz o backup agora. Devolve uma frase dizendo o que deu certo. */
    fun runNow(ctx: Context): String {
        val s = Store(ctx)
        val json = s.exportAll()
        val msgs = mutableListOf<String>()
        val local = saveToDownloads(ctx, json)
        msgs += if (local) "salvo em Downloads/GalvasHub" else "não consegui salvar nos Downloads"
        if (ghToken(s).isNotBlank()) msgs += if (saveToGitHub(s, json)) "enviado ao GitHub" else "falhou no GitHub (confira o token)"
        val msg = msgs.joinToString(" e ").replaceFirstChar { it.uppercase() } + "."
        if (local) s.putLong("bkLast", System.currentTimeMillis())
        s.putString("bkMsg", msg)
        return msg
    }

    private fun saveToDownloads(ctx: Context, json: String): Boolean = runCatching {
        if (Build.VERSION.SDK_INT >= 29) {
            val cr = ctx.contentResolver
            val col = MediaStore.Downloads.EXTERNAL_CONTENT_URI
            val rel = Environment.DIRECTORY_DOWNLOADS + "/GalvasHub/"
            // substitui o arquivo de ontem
            cr.query(col, arrayOf(MediaStore.MediaColumns._ID), "${MediaStore.MediaColumns.DISPLAY_NAME}=? AND ${MediaStore.MediaColumns.RELATIVE_PATH}=?",
                arrayOf(FILE, rel), null)?.use { c ->
                while (c.moveToNext()) cr.delete(android.content.ContentUris.withAppendedId(col, c.getLong(0)), null, null)
            }
            val uri = cr.insert(col, ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, FILE)
                put(MediaStore.MediaColumns.MIME_TYPE, "application/json")
                put(MediaStore.MediaColumns.RELATIVE_PATH, rel)
            }) ?: return@runCatching false
            cr.openOutputStream(uri)?.use { it.write(json.toByteArray()) }
            true
        } else {
            val dir = ctx.getExternalFilesDir(null) ?: return@runCatching false
            java.io.File(dir, FILE).writeText(json); true
        }
    }.getOrDefault(false)

    /** Envia para um repositório PRIVADO no GitHub (o token precisa poder escrever só nele). */
    private fun saveToGitHub(s: Store, json: String): Boolean = runCatching {
        val api = "https://api.github.com/repos/${ghUser(s)}/${ghRepo(s)}/contents/$FILE"
        fun open(method: String) = (URL(api).openConnection() as HttpURLConnection).apply {
            requestMethod = method; connectTimeout = 10_000; readTimeout = 20_000
            setRequestProperty("Authorization", "Bearer ${ghToken(s)}")
            setRequestProperty("Accept", "application/vnd.github+json")
        }
        val sha = open("GET").let { c -> if (c.responseCode == 200) JSONObject(c.inputStream.bufferedReader().readText()).optString("sha") else null }
        val body = JSONObject().put("message", "Backup ${LocalDate.now()}")
            .put("content", Base64.encodeToString(json.toByteArray(), Base64.NO_WRAP)).apply { if (!sha.isNullOrBlank()) put("sha", sha) }
        val c = open("PUT").apply { doOutput = true; setRequestProperty("Content-Type", "application/json") }
        c.outputStream.use { it.write(body.toString().toByteArray()) }
        c.responseCode in 200..201
    }.getOrDefault(false)
}

/** Recebe: fim do foco e backup de todo dia. */
class RoutineReceiver : BroadcastReceiver() {
    companion object {
        const val FOCUS_DONE = "com.galvas.hub.FOCUS_DONE"
        const val BACKUP = "com.galvas.hub.BACKUP"
    }

    override fun onReceive(ctx: Context, intent: Intent) {
        when (intent.action) {
            FOCUS_DONE -> Focus.finish(ctx)
            BACKUP -> {
                val done = goAsync()
                CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
                    runCatching { Backup.runNow(ctx) }
                    done.finish()
                }
            }
        }
    }
}
