package com.galvas.hub.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate

data class Task(val id: Long, val text: String, val done: Boolean = false)
data class Note(val id: Long, val text: String, val created: Long)
data class Habit(val id: Long, val name: String, val color: Long, val days: Set<Long>) {
    fun doneOn(day: Long) = day in days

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
        Habit(o.getLong("id"), o.getString("name"), o.getLong("color"), (0 until d.length()).map { d.getLong(it) }.toSet())
    }

    fun saveHabits(list: List<Habit>) = put("habits", JSONArray().apply {
        list.forEach { h ->
            put(
                JSONObject().put("id", h.id).put("name", h.name).put("color", h.color)
                    .put("days", JSONArray().apply { h.days.forEach { put(it) } })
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
    fun exportAll(): String = JSONObject()
        .put("app", "GalvasHub").put("version", 1)
        .put("tasks", JSONArray(p.getString("tasks", "[]")))
        .put("notes", JSONArray(p.getString("notes", "[]")))
        .put("habits", JSONArray(p.getString("habits", "[]")))
        .toString(2)

    /** Troca os dados pelos do arquivo. Lança exceção se o arquivo for inválido. */
    fun importAll(text: String) {
        val o = JSONObject(text)
        val tasks = o.optJSONArray("tasks") ?: JSONArray()
        val notes = o.optJSONArray("notes") ?: JSONArray()
        val habits = o.optJSONArray("habits") ?: JSONArray()
        val old = listOf("tasks", "notes", "habits").associateWith { p.getString(it, null) }
        p.edit()
            .putString("tasks", tasks.toString())
            .putString("notes", notes.toString())
            .putString("habits", habits.toString())
            .commit()
        try {
            loadTasks(); loadNotes(); loadHabits() // valida lendo de volta
        } catch (e: Exception) {
            val ed = p.edit()
            old.forEach { (k, v) -> if (v == null) ed.remove(k) else ed.putString(k, v) }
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
