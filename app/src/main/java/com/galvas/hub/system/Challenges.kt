package com.galvas.hub.system

import android.Manifest
import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.galvas.hub.R
import com.galvas.hub.data.Habit
import com.galvas.hub.data.Store
import org.json.JSONArray
import org.json.JSONObject
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import kotlin.random.Random

/** Um tipo de desafio que você pode ligar ou desligar. */
data class ChType(val id: String, val name: String, val emoji: String)

/**
 * Desafios: quando você está em casa (fim de semana, ou todo dia se estiver de férias),
 * o app manda um desafio rápido: exercício, leitura, alongamento… Você escolhe o nível,
 * quantas vezes por dia, o horário e os tipos. Cada desafio feito conta na sua sequência.
 */
object Challenges {
    const val TAB = 22
    const val HABIT = "Desafios"

    val TYPES = listOf(
        ChType("fisico", "Físico", "💪"), ChType("along", "Alongamento", "🧘"), ChType("leitura", "Leitura", "📖"),
        ChType("mente", "Mente", "🧠"), ChType("saude", "Saúde", "💧"), ChType("casa", "Organizar", "🧹"),
        ChType("criativo", "Criativo", "🎨"), ChType("estudo", "Estudo", "🛠️"), ChType("caca", "Caça ao tesouro", "🔎"),
    )
    val LEVELS = listOf("Leve", "Médio", "Puxado")

    // ---------- ajustes ----------
    fun on(s: Store) = s.getBool("chOn", false)
    fun vacation(s: Store) = s.getBool("chVacation", false)
    fun perDay(s: Store) = s.getLong("chPerDay", 3).toInt()
    fun level(s: Store) = s.getLong("chLevel", 1).toInt()
    fun from(s: Store) = s.getLong("chFrom", 9).toInt()
    fun to(s: Store) = s.getLong("chTo", 21).toInt()
    fun onlyHome(s: Store) = s.getBool("chHome", true)
    fun types(s: Store): Set<String> = s.getString("chTypes", "fisico,along,leitura,saude,caca").split(',').filter { it.isNotBlank() }.toSet()
    fun hasHome(s: Store) = s.getString("chHomeLat", "").isNotBlank()

    // ---------- desafios (o número cresce com o nível) ----------
    private fun bank(type: String, lv: Int): List<String> {
        val m = listOf(1f, 1.8f, 3f)[lv]
        fun n(base: Int) = (base * m).toInt()
        return when (type) {
            "fisico" -> listOf("Faça ${n(10)} agachamentos", "Faça ${n(15)} polichinelos", "Faça ${n(6)} flexões (pode ser no joelho)",
                "Prancha por ${n(20)} segundos", "Suba e desça a escada ${n(2)} vezes", "${n(20)} abdominais", "Corrida parada por ${n(30)} segundos",
                "${n(10)} afundos (cada perna)", "Pule corda imaginária por ${n(40)} segundos")
            "along" -> listOf("Alongue o pescoço e os ombros por ${n(1)} minuto", "Encoste as mãos no chão e segure ${n(20)} segundos",
                "Alongue as costas: braços pra cima, ${n(5)} respirações fundas", "Gire os punhos e tornozelos ${n(10)} vezes cada",
                "Alongue as pernas por ${n(1)} minuto (cada lado)")
            "leitura" -> listOf("Leia ${n(5)} páginas de um livro", "Leia um artigo sobre algo do seu curso por ${n(5)} minutos",
                "Leia ${n(3)} páginas e conte o que entendeu em voz alta", "Leia um capítulo de algo que você curte")
            "mente" -> listOf("Feche os olhos e respire fundo por ${n(1)} minuto", "Escreva ${n(3)} coisas boas do seu dia",
                "Resolva de cabeça: ${Random.nextInt(12, 40)} × ${Random.nextInt(3, 9)}", "Diga ${n(5)} palavras que começam com ${"BCDFGLMPRST".random()}",
                "Fique ${n(3)} minutos sem celular")
            "saude" -> listOf("Beba ${n(1)} copo${if (n(1) > 1) "s" else ""} de água agora", "Coma uma fruta", "Vá tomar ${n(5)} minutos de sol",
                "Saia da tela por ${n(5)} minutos e olhe para longe", "Arrume a postura e respire fundo ${n(5)} vezes")
            "casa" -> listOf("Arrume a cama", "Organize sua mesa por ${n(5)} minutos", "Guarde ${n(5)} coisas que estão fora do lugar",
                "Leve o lixo pra fora", "Lave a louça que estiver na pia")
            "criativo" -> listOf("Desenhe um bicho do seu jogo em ${n(5)} minutos", "Escreva uma ideia nova para o seu jogo",
                "Tire uma foto bonita de algo da sua casa", "Faça um rabisco de um personagem novo")
            "estudo" -> listOf("Revise ${n(5)} minutos de uma matéria do SENAI", "Explique em voz alta como funciona um motor diesel",
                "Desenhe de memória um componente de máquina pesada", "Faça ${n(3)} perguntas de prova sobre o que você estudou")
            "caca" -> HUNT.shuffled().take(1 + lv).let { listOf("Ache e fotografe: " + it.joinToString(" + ")) }
            else -> listOf("Levante e dê uma volta pela casa")
        }
    }

    /** Coisas para a Caça ao tesouro (a IA confere na foto). Nível maior = mais coisas na mesma foto. */
    val HUNT = listOf("algo vermelho", "uma colher", "algo redondo", "um livro", "uma planta", "algo com rodas", "uma chave",
        "algo macio", "um copo", "algo azul", "uma ferramenta", "algo com um número escrito", "um calçado", "uma fruta",
        "algo que faz barulho", "um carregador", "algo de metal", "um controle", "algo amarelo", "uma caneta")

    fun isHunt(cur: JSONObject?) = cur?.optString("type") == "caca"

    fun pick(ctx: Context): Pair<ChType, String> {
        val s = Store(ctx)
        val ts = TYPES.filter { it.id in types(s) }.ifEmpty { TYPES.take(1) }
        val t = ts.random()
        return t to bank(t.id, level(s)).random()
    }

    fun current(ctx: Context): JSONObject? = runCatching { JSONObject(Store(ctx).getString("chNow", "")) }.getOrNull()
    private fun setCurrent(ctx: Context, t: ChType, text: String) =
        Store(ctx).putString("chNow", JSONObject().put("type", t.id).put("emoji", t.emoji).put("text", text).put("t", System.currentTimeMillis()).toString())

    // ---------- hoje vale? (fim de semana ou férias) e está em casa? ----------
    fun dayAllowed(s: Store, d: LocalDate = LocalDate.now()) =
        vacation(s) || d.dayOfWeek == DayOfWeek.SATURDAY || d.dayOfWeek == DayOfWeek.SUNDAY

    @SuppressLint("MissingPermission")
    fun lastLocation(ctx: Context): Location? {
        if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED) return null
        val lm = ctx.getSystemService(LocationManager::class.java) ?: return null
        return lm.getProviders(true).mapNotNull { runCatching { lm.getLastKnownLocation(it) }.getOrNull() }.maxByOrNull { it.time }
    }

    /** true = em casa; false = fora; null = não deu para saber. */
    fun atHome(ctx: Context): Boolean? {
        val s = Store(ctx)
        val lat = s.getString("chHomeLat", "").toDoubleOrNull() ?: return null
        val lon = s.getString("chHomeLon", "").toDoubleOrNull() ?: return null
        val l = lastLocation(ctx) ?: return null
        if (System.currentTimeMillis() - l.time > 3 * 3600_000L) return null // posição velha demais
        val r = FloatArray(1); Location.distanceBetween(lat, lon, l.latitude, l.longitude, r)
        return r[0] < 250f
    }

    fun saveHome(ctx: Context): Boolean {
        val l = lastLocation(ctx) ?: return false
        Store(ctx).putString("chHomeLat", l.latitude.toString()); Store(ctx).putString("chHomeLon", l.longitude.toString())
        return true
    }

    // ---------- agenda ----------
    private fun pi(ctx: Context, action: String, code: Int) = PendingIntent.getBroadcast(
        ctx, code, Intent(ctx, ChallengeReceiver::class.java).setAction(action),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    /** Sorteia os horários do dia (bem espalhados) e agenda o próximo. */
    fun schedule(ctx: Context) {
        val s = Store(ctx)
        val am = ctx.getSystemService(AlarmManager::class.java) ?: return
        am.cancel(pi(ctx, ChallengeReceiver.FIRE, 430))
        if (!on(s)) return
        val now = LocalDateTime.now()
        val today = LocalDate.now().toEpochDay()
        var slots = JSONArray(s.getString("chSlots", "[]")).let { a -> (0 until a.length()).map { a.getLong(it) } }
        if (s.getLong("chSlotsDay", -1) != today || slots.isEmpty()) {
            slots = makeSlots(s, LocalDate.now()); s.putLong("chSlotsDay", today)
            s.putString("chSlots", JSONArray(slots).toString())
        }
        val next = slots.firstOrNull { it > System.currentTimeMillis() + 30_000 }
            ?: makeSlots(s, now.toLocalDate().plusDays(1)).first().also {
                s.putLong("chSlotsDay", today + 1); s.putString("chSlots", JSONArray(makeSlots(s, now.toLocalDate().plusDays(1))).toString())
            }
        am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next, pi(ctx, ChallengeReceiver.FIRE, 430))
        s.putLong("chNext", next)
    }

    private fun makeSlots(s: Store, day: LocalDate): List<Long> {
        val n = perDay(s).coerceIn(1, 8)
        val a = from(s); val b = maxOf(to(s), a + 1)
        val span = (b - a) * 60f / n
        return (0 until n).map { i ->
            val minute = (a * 60 + span * i + Random.nextFloat() * span * 0.8f).toInt()
            day.atStartOfDay().plusMinutes(minute.toLong()).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        }
    }

    /** Hora do desafio: confere o dia e se está em casa; se sim, manda a notificação. */
    fun fire(ctx: Context) {
        val s = Store(ctx)
        if (on(s) && dayAllowed(s)) {
            val home = if (onlyHome(s) && hasHome(s)) atHome(ctx) else true
            if (home != false) { val (t, text) = pick(ctx); setCurrent(ctx, t, text); notifyNow(ctx, t, text) }
        }
        schedule(ctx)
    }

    /** Novo desafio agora (botão "Me dá um desafio"). */
    fun now(ctx: Context): Pair<ChType, String> { val p = pick(ctx); setCurrent(ctx, p.first, p.second); return p }

    @SuppressLint("MissingPermission")
    fun notifyNow(ctx: Context, t: ChType, text: String, title: String? = null) {
        val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
        nm.createNotificationChannel(NotificationChannel("desafios", "Desafios", NotificationManager.IMPORTANCE_DEFAULT))
        val open = PendingIntent.getActivity(ctx, 431, Launch.tab(ctx, TAB), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val n = NotificationCompat.Builder(ctx, "desafios").setSmallIcon(R.drawable.ic_stat_hub)
            .setContentTitle(title ?: "${t.emoji} Desafio ${t.name.lowercase()}").setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text)).setContentIntent(open).setAutoCancel(true)
            .apply { if (t.id == "caca") addAction(0, "Tirar foto", open) else addAction(0, "Feito ✓", pi(ctx, ChallengeReceiver.DONE, 432)) }
            .addAction(0, "Trocar", pi(ctx, ChallengeReceiver.SWAP, 433))
            .build()
        runCatching { nm.notify(430, n) }
    }

    /** Desafio feito: guarda, marca o hábito "Desafios" (conta na sequência). */
    fun done(ctx: Context) {
        val s = Store(ctx)
        val cur = current(ctx) ?: return
        val log = JSONArray(s.getString("chLog", "[]"))
        log.put(JSONObject().put("day", LocalDate.now().toEpochDay()).put("type", cur.optString("type")).put("text", cur.optString("text")))
        s.putString("chLog", JSONArray((maxOf(0, log.length() - 300) until log.length()).map { log.get(it) }).toString())
        s.putString("chNow", "")
        val today = LocalDate.now().toEpochDay()
        val habits = s.loadHabits().toMutableList()
        var i = habits.indexOfFirst { it.name.equals(HABIT, true) }
        if (i < 0) { habits.add(Habit(System.currentTimeMillis(), HABIT, 0xFFFF8A2A, emptySet(), "🎯", created = today)); i = habits.lastIndex }
        val h = habits[i]; val t = java.time.LocalTime.now()
        habits[i] = h.copy(days = h.days + today, counts = h.counts + (today to h.countOn(today) + 1), times = h.times + (today to t.hour * 60 + t.minute))
        s.saveHabits(habits)
        DesktopLink.dataVersion++
        ctx.getSystemService(NotificationManager::class.java)?.cancel(430)
        // os bichinhos do Tédio que estiverem na tela comemoram
        android.os.Handler(android.os.Looper.getMainLooper()).post { Pets.celebrate(listOf("Desafio feito!", "Boa, monstro!", "Mandou bem!").random()) }
    }

    /** Pausa do jogo: um desafio físico rápido (usa o seu nível). */
    fun gameBreak(ctx: Context, minutes: Int) {
        val t = TYPES.first { it.id == if (Random.nextBoolean()) "fisico" else "along" }
        val text = bank(t.id, level(Store(ctx))).random()
        setCurrent(ctx, t, text)
        notifyNow(ctx, t, "Você tá jogando há $minutes min. Pausa rápida: $text", "🎮 Pausa do jogo")
    }

    fun todayDone(ctx: Context): Int {
        val a = JSONArray(Store(ctx).getString("chLog", "[]")); val d = LocalDate.now().toEpochDay()
        return (0 until a.length()).count { a.getJSONObject(it).optLong("day") == d }
    }
    fun totalDone(ctx: Context) = JSONArray(Store(ctx).getString("chLog", "[]")).length()
}

class ChallengeReceiver : BroadcastReceiver() {
    companion object {
        const val FIRE = "com.galvas.hub.CH_FIRE"
        const val DONE = "com.galvas.hub.CH_DONE"
        const val SWAP = "com.galvas.hub.CH_SWAP"
        const val EXAM = "com.galvas.hub.EXAM_REMIND"
    }
    override fun onReceive(ctx: Context, i: Intent) {
        when (i.action) {
            FIRE -> Challenges.fire(ctx)
            DONE -> Challenges.done(ctx)
            SWAP -> {
                val (t, text) = Challenges.now(ctx)
                // reenvia a notificação com o desafio novo
                Challenges.notifyNow(ctx, t, text)
            }
            EXAM -> Exam.remind(ctx)
            Intent.ACTION_BOOT_COMPLETED -> { Challenges.schedule(ctx); Exam.schedule(ctx) }
        }
    }
}

/**
 * Pausa do jogo: o serviço de acessibilidade avisa qual app está na frente.
 * Se for um jogo e você ficar [minutes] seguidos nele (saídas de até 5 min não zeram), chega um desafio físico.
 */
object GameBreak {
    fun on(s: Store) = s.getBool("gbOn", true)
    fun minutes(s: Store) = s.getLong("gbMin", 60).toInt()

    private val h = android.os.Handler(android.os.Looper.getMainLooper())
    private val games = mutableMapOf<String, Boolean>()
    private var inGame = false
    private var sessionStart = 0L
    private var leftAt = 0L
    private var nextWarn = 0L
    private var appCtx: Context? = null

    @Suppress("DEPRECATION")
    private fun isGame(ctx: Context, pkg: String) = games.getOrPut(pkg) {
        runCatching {
            val ai = ctx.packageManager.getApplicationInfo(pkg, 0)
            ai.category == android.content.pm.ApplicationInfo.CATEGORY_GAME || (ai.flags and android.content.pm.ApplicationInfo.FLAG_IS_GAME) != 0
        }.getOrDefault(false)
    }

    private val check = Runnable {
        val c = appCtx ?: return@Runnable
        val s = Store(c)
        if (!inGame || !on(s)) return@Runnable
        val now = System.currentTimeMillis()
        if (now >= nextWarn - 1000) {
            Challenges.gameBreak(c, ((now - sessionStart) / 60_000).toInt())
            nextWarn = now + minutes(s) * 60_000L
        }
        arm()
    }

    private fun arm() { h.removeCallbacks(check); h.postDelayed(check, (nextWarn - System.currentTimeMillis()).coerceAtLeast(5_000)) }

    fun onApp(ctx: Context, pkg: String) {
        appCtx = ctx.applicationContext
        val now = System.currentTimeMillis()
        val game = isGame(ctx, pkg)
        if (game && !inGame) {
            if (sessionStart == 0L || now - leftAt > 5 * 60_000) { sessionStart = now; nextWarn = now + minutes(Store(ctx)) * 60_000L }
            inGame = true; arm()
        } else if (!game && inGame) {
            inGame = false; leftAt = now; h.removeCallbacks(check)
        }
    }
}
