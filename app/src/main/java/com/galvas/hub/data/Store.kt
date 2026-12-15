package com.galvas.hub.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate

data class Task(val id: Long, val text: String, val done: Boolean = false)
data class Note(val id: Long, val text: String, val created: Long)
data class Habit(
    val id: Long,
    val name: String,
    val color: Long,
    val days: Set<Long>,
    val icon: String = "",
    val counts: Map<Long, Int> = emptyMap(),   // check-ins por dia (para o "✓ x 3")
    val times: Map<Long, Int> = emptyMap(),    // minuto do dia do último check-in (para o horário médio)
    val created: Long = 0,
) {
    fun doneOn(day: Long) = day in days
    fun countOn(day: Long) = if (day in days) (counts[day] ?: 1) else 0
    fun total() = days.sumOf { counts[it] ?: 1 }

    /** Maior sequência de dias seguidos de todos os tempos. */
    fun longest(): Int {
        var best = 0; var cur = 0; var prev = Long.MIN_VALUE
        days.sorted().forEach { d -> cur = if (d == prev + 1) cur + 1 else 1; best = maxOf(best, cur); prev = d }
        return best
    }

    /** Dias seguidos até hoje (ou até ontem, se hoje ainda não foi feito). */
    fun streak(today: Long = LocalDate.now().toEpochDay()): Int {
        var d = if (today in days) today else today - 1
        var c = 0
        while (d in days) { c++; d-- }
        return c
    }
}

/** Tudo fica salvo no próprio celular (SharedPreferences em JSON). */
class Store(ctx: Context) {
    private val p = ctx.getSharedPreferences("hub", Context.MODE_PRIVATE)

    fun loadTasks(): List<Task> = arr("tasks").map {
        Task(it.getLong("id"), it.getString("text"), it.optBoolean("done"))
    }

    fun saveTasks(list: List<Task>) = put("tasks", JSONArray().apply {
        list.forEach { put(JSONObject().put("id", it.id).put("text", it.text).put("done", it.done)) }
    })

    fun loadNotes(): List<Note> = arr("notes").map {
        Note(it.getLong("id"), it.getString("text"), it.getLong("created"))
    }

    fun saveNotes(list: List<Note>) = put("notes", JSONArray().apply {
        list.forEach { put(JSONObject().put("id", it.id).put("text", it.text).put("created", it.created)) }
    })

    fun loadHabits(): List<Habit> = arr("habits").map { o ->
        val d = o.getJSONArray("days")
        fun map(k: String): Map<Long, Int> = o.optJSONObject(k)?.let { m -> m.keys().asSequence().associate { it.toLong() to m.getInt(it) } } ?: emptyMap()
        Habit(
            o.getLong("id"), o.getString("name"), o.getLong("color"), (0 until d.length()).map { d.getLong(it) }.toSet(),
            o.optString("icon", ""), map("counts"), map("times"), o.optLong("created", 0),
        )
    }

    fun saveHabits(list: List<Habit>) = put("habits", JSONArray().apply {
        list.forEach { h ->
            put(
                JSONObject().put("id", h.id).put("name", h.name).put("color", h.color)
                    .put("days", JSONArray().apply { h.days.forEach { put(it) } })
                    .put("icon", h.icon).put("created", h.created)
                    .put("counts", JSONObject().apply { h.counts.forEach { (k, v) -> put(k.toString(), v) } })
                    .put("times", JSONObject().apply { h.times.forEach { (k, v) -> put(k.toString(), v) } })
            )
        }
    })

    fun getLong(key: String, def: Long) = p.getLong(key, def)
    fun putLong(key: String, value: Long) = p.edit().putLong(key, value).apply()
    fun getString(key: String, def: String) = p.getString(key, def) ?: def
    fun putString(key: String, value: String) = p.edit().putString(key, value).apply()
    fun getBool(key: String, def: Boolean) = p.getBoolean(key, def)
    fun putBool(key: String, value: Boolean) = p.edit().putBoolean(key, value).apply()

    // ---------- Backup ----------
    /** Chaves que NÃO vão para o backup (senhas, tokens e coisas só deste aparelho). */
    private val secret = setOf("aiKey", "pinToken", "bkGhToken", "pcMacs", "pcIp", "desktopPin", "briefDay", "focusEnd", "spAccess", "spRefresh", "spVerifier", "spExpires")

    /** Tudo do app (tarefas, hábitos, humor, cofre, gastos, macros, ajustes…), menos senhas e tokens. */
    fun exportAll(): String {
        val all = JSONObject()
        p.all.forEach { (k, v) ->
            if (k in secret || v == null) return@forEach
            all.put(k, when (v) {
                is String -> JSONObject().put("t", "s").put("v", v)
                is Boolean -> JSONObject().put("t", "b").put("v", v)
                is Int -> JSONObject().put("t", "i").put("v", v)
                is Long -> JSONObject().put("t", "l").put("v", v)
                is Float -> JSONObject().put("t", "f").put("v", v.toDouble())
                else -> return@forEach
            })
        }
        return JSONObject().put("app", "GalvasHub").put("version", 2)
            .put("date", java.time.LocalDateTime.now().toString())
            .put("tasks", JSONArray(p.getString("tasks", "[]")))
            .put("notes", JSONArray(p.getString("notes", "[]")))
            .put("habits", JSONArray(p.getString("habits", "[]")))
            .put("all", all)
            .toString(2)
    }

    /** Troca os dados pelos do arquivo. Lança exceção se o arquivo for inválido. */
    fun importAll(text: String) {
        val o = JSONObject(text)
        val snapshot = HashMap(p.all)
        try {
            val ed = p.edit()
            val all = o.optJSONObject("all")
            if (all != null) {
                // versão 2: restaura tudo
                all.keys().forEach { k ->
                    if (k in secret) return@forEach
                    val e = all.getJSONObject(k)
                    when (e.getString("t")) {
                        "s" -> ed.putString(k, e.getString("v"))
                        "b" -> ed.putBoolean(k, e.getBoolean("v"))
                        "i" -> ed.putInt(k, e.getInt("v"))
                        "l" -> ed.putLong(k, e.getLong("v"))
                        "f" -> ed.putFloat(k, e.getDouble("v").toFloat())
                    }
                }
            } else {
                ed.putString("tasks", (o.optJSONArray("tasks") ?: JSONArray()).toString())
                    .putString("notes", (o.optJSONArray("notes") ?: JSONArray()).toString())
                    .putString("habits", (o.optJSONArray("habits") ?: JSONArray()).toString())
            }
            ed.commit()
            loadTasks(); loadNotes(); loadHabits() // valida lendo de volta
        } catch (e: Exception) {
            val ed = p.edit().clear()
            snapshot.forEach { (k, v) ->
                when (v) {
                    is String -> ed.putString(k, v); is Boolean -> ed.putBoolean(k, v); is Int -> ed.putInt(k, v)
                    is Long -> ed.putLong(k, v); is Float -> ed.putFloat(k, v)
                    is Set<*> -> ed.putStringSet(k, v.filterIsInstance<String>().toSet())
                }
            }
            ed.commit()
            throw e
        }
    }

    private fun arr(key: String): List<JSONObject> {
        val s = p.getString(key, null) ?: return emptyList()
        val a = JSONArray(s)
        return (0 until a.length()).map { a.getJSONObject(it) }
    }

    private fun put(key: String, a: JSONArray) = p.edit().putString(key, a.toString()).apply()
}
