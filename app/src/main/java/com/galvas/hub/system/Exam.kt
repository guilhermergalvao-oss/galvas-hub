package com.galvas.hub.system

import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.galvas.hub.R
import com.galvas.hub.data.Store
import com.galvas.hub.voice.Ai
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/** Uma pergunta de múltipla escolha: [a] = índice da certa, [e] = explicação curta. */
data class ExamQ(val q: String, val o: List<String>, val a: Int, val e: String)

/** Uma matéria para estudar (vem de um documento lido no Leitor). [date] = dia da prova (epochDay) ou -1. */
data class ExamSet(val id: Long, val title: String, val date: Long, val qs: List<ExamQ>)

/**
 * Modo prova: a IA lê o documento uma vez e cria um banco de perguntas.
 * Todo dia, no horário escolhido, o app lembra de treinar 10 minutos (até o dia da prova).
 */
object Exam {
    const val TAB = 23
    const val SESSION_MIN = 10

    fun on(s: Store) = s.getBool("exOn", true)
    fun hour(s: Store) = s.getLong("exHour", 19).toInt()

    // ---------- banco de perguntas ----------
    fun sets(s: Store): List<ExamSet> = runCatching {
        val a = JSONArray(s.getString("exSets", "[]"))
        (0 until a.length()).map { i ->
            val o = a.getJSONObject(i); val qa = o.getJSONArray("qs")
            ExamSet(o.getLong("id"), o.getString("title"), o.optLong("date", -1), (0 until qa.length()).mapNotNull { j -> parseQ(qa.getJSONObject(j)) })
        }
    }.getOrDefault(emptyList())

    private fun parseQ(o: JSONObject): ExamQ? = runCatching {
        val op = o.getJSONArray("o")
        val opts = (0 until op.length()).map { op.getString(it) }
        val a = o.getInt("a")
        if (opts.size < 2 || a !in opts.indices) null else ExamQ(o.getString("q"), opts, a, o.optString("e"))
    }.getOrNull()

    fun saveSets(s: Store, list: List<ExamSet>) {
        s.putString("exSets", JSONArray().apply {
            list.forEach { x ->
                put(JSONObject().put("id", x.id).put("title", x.title).put("date", x.date).put("qs", JSONArray().apply {
                    x.qs.forEach { q -> put(JSONObject().put("q", q.q).put("o", JSONArray(q.o)).put("a", q.a).put("e", q.e)) }
                }))
            }
        }.toString())
    }

    fun setDate(s: Store, id: Long, date: Long) = saveSets(s, sets(s).map { if (it.id == id) it.copy(date = date) else it })
    fun delete(s: Store, id: Long) = saveSets(s, sets(s).filter { it.id != id })

    /** Pede para a IA criar as perguntas a partir das páginas (fotos/PDF). Devolve o aviso de erro, ou null se deu certo. */
    suspend fun create(ctx: Context, pages: List<Pair<String, String>>, title: String?): String? {
        val s = Store(ctx)
        val sys = """
            Você cria perguntas de prova para um aluno de curso técnico em Manutenção de Máquinas Pesadas (SENAI).
            Use SOMENTE o conteúdo do documento. Escreva em português do Brasil, simples e direto.
            Responda só com JSON no formato:
            {"title": "assunto curto (até 4 palavras)", "qs": [{"q": "pergunta", "o": ["opção A", "opção B", "opção C", "opção D"], "a": 0, "e": "explicação curta de por que é a certa"}]}
            Crie 25 perguntas variadas, 4 opções cada, só uma certa, posição da certa variando. Sem markdown.
        """.trimIndent()
        val parts = JSONArray()
        pages.forEach { (mime, b64) -> parts.put(Ai.filePart(mime, b64)) }
        parts.put(Ai.textPart("Crie o banco de perguntas desse documento."))
        val (txt, err) = Ai.generate(s, sys, parts, maxTokens = 8000, temp = 0.5, json = true)
        if (txt == null) return err
        val o = runCatching { JSONObject(txt) }.getOrNull() ?: return "A IA não mandou as perguntas direito. Tente de novo."
        val qa = o.optJSONArray("qs") ?: return "A IA não mandou as perguntas direito. Tente de novo."
        val qs = (0 until qa.length()).mapNotNull { runCatching { parseQ(qa.getJSONObject(it)) }.getOrNull() }
        if (qs.size < 3) return "A IA criou poucas perguntas. Tente com fotos mais nítidas."
        val name = title?.takeIf { it.isNotBlank() } ?: o.optString("title").ifBlank { "Matéria" }
        saveSets(s, sets(s) + ExamSet(System.currentTimeMillis(), name, -1, qs))
        schedule(ctx)
        return null
    }

    // ---------- treino de hoje ----------
    private fun todayKey() = "exDay${LocalDate.now().toEpochDay()}"
    /** (respondidas, certas, segundos treinados) hoje. */
    fun today(s: Store): Triple<Int, Int, Int> = runCatching {
        val o = JSONObject(s.getString(todayKey(), "{}"))
        Triple(o.optInt("n"), o.optInt("ok"), o.optInt("sec"))
    }.getOrDefault(Triple(0, 0, 0))

    fun record(s: Store, right: Boolean, sec: Int) {
        val (n, ok, t) = today(s)
        s.putString(todayKey(), JSONObject().put("n", n + 1).put("ok", ok + if (right) 1 else 0).put("sec", t + sec).toString())
    }

    /** Dias seguidos com pelo menos 10 minutos de treino. */
    fun streak(s: Store): Int {
        var d = LocalDate.now(); var n = 0
        fun sec(day: LocalDate) = runCatching { JSONObject(s.getString("exDay${day.toEpochDay()}", "{}")).optInt("sec") }.getOrDefault(0)
        if (sec(d) < SESSION_MIN * 60) d = d.minusDays(1)
        while (sec(d) >= SESSION_MIN * 60) { n++; d = d.minusDays(1) }
        return n
    }

    // ---------- lembrete diário ----------
    private fun pi(ctx: Context) = PendingIntent.getBroadcast(
        ctx, 440, Intent(ctx, ChallengeReceiver::class.java).setAction(ChallengeReceiver.EXAM),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun active(s: Store) = sets(s).any { it.date < 0 || it.date >= LocalDate.now().toEpochDay() }

    fun schedule(ctx: Context) {
        val s = Store(ctx)
        val am = ctx.getSystemService(AlarmManager::class.java) ?: return
        am.cancel(pi(ctx))
        if (!on(s) || !active(s)) return
        var t = LocalDate.now().atTime(hour(s), 0)
        if (!t.isAfter(LocalDateTime.now().plusMinutes(1))) t = t.plusDays(1)
        am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, t.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(), pi(ctx))
    }

    @SuppressLint("MissingPermission")
    fun remind(ctx: Context) {
        val s = Store(ctx)
        if (on(s) && active(s) && today(s).third < SESSION_MIN * 60) {
            val next = sets(s).filter { it.date >= LocalDate.now().toEpochDay() }.minByOrNull { it.date }
            val text = next?.let {
                val days = it.date - LocalDate.now().toEpochDay()
                "Prova de ${it.title} " + when (days) { 0L -> "é hoje!"; 1L -> "é amanhã!"; else -> "em $days dias." } + " Bora treinar 10 minutos."
            } ?: "Bora treinar 10 minutos de perguntas?"
            val nm = ctx.getSystemService(NotificationManager::class.java)
            nm?.createNotificationChannel(NotificationChannel("prova", "Modo prova", NotificationManager.IMPORTANCE_DEFAULT))
            val open = PendingIntent.getActivity(ctx, 441, Launch.tab(ctx, TAB), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            runCatching {
                nm?.notify(440, NotificationCompat.Builder(ctx, "prova").setSmallIcon(R.drawable.ic_stat_hub)
                    .setContentTitle("📝 Modo prova").setContentText(text).setContentIntent(open).setAutoCancel(true).build())
            }
        }
        schedule(ctx)
    }
}
