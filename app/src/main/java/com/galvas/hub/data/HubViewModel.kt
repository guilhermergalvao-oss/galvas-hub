package com.galvas.hub.data

import android.app.Application
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.galvas.hub.system.Agenda
import com.galvas.hub.system.Alarms
import com.galvas.hub.system.HubWidget
import com.galvas.hub.system.Reminders
import com.galvas.hub.system.CalEvent
import com.galvas.hub.system.StepTracker
import com.galvas.hub.system.Weather
import com.galvas.hub.system.fetchWeather
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate

data class ChatMsg(val fromMe: Boolean, val text: String)

class HubViewModel(app: Application) : AndroidViewModel(app) {
    private val store = Store(app)
    val steps = StepTracker(app, store)

    val tasks = mutableStateListOf<Task>().apply { addAll(store.loadTasks()) }
    val notes = mutableStateListOf<Note>().apply { addAll(store.loadNotes()) }
    val habits = mutableStateListOf<Habit>().apply { addAll(store.loadHabits()) }
    val chat = mutableStateListOf<ChatMsg>()

    val keepScreenOn = mutableStateOf(store.getBool("keepOn", false))

    /** Cards da tela inicial: ordem e quais aparecem. */
    val home = mutableStateOf(HomeLayout.load(store))
    fun setHome(h: HomeLayout) { home.value = h; h.save(store) }

    // Clima, agenda e alarme
    val weather = mutableStateOf<Weather?>(null)
    val weatherLoading = mutableStateOf(false)
    private var weatherAt = 0L
    val events = mutableStateListOf<CalEvent>()
    val nextAlarm = mutableStateOf<Long?>(null)

    // Navegação própria (OpenStreetMap)
    val nav = com.galvas.hub.system.NavEngine(app)

    /** Atualiza o clima (no máximo a cada 15 min, a não ser que force). */
    fun refreshWeather(force: Boolean = false) {
        if (weatherLoading.value) return
        if (!force && weather.value != null && System.currentTimeMillis() - weatherAt < 15 * 60_000) return
        weatherLoading.value = true
        viewModelScope.launch {
            fetchWeather(getApplication())?.let { weather.value = it; weatherAt = System.currentTimeMillis() }
            weatherLoading.value = false
        }
    }

    fun refreshAgenda() {
        viewModelScope.launch {
            // a leitura do calendário fica fora da tela, para o app não engasgar ao abrir
            val list = withContext(Dispatchers.IO) { Agenda.load(getApplication()) }
            events.clear()
            events.addAll(list)
            nextAlarm.value = Alarms.next(getApplication())
        }
    }
    val stepGoal = 10_000

    private fun newId() = System.currentTimeMillis() + (0..999).random()
    fun today() = LocalDate.now().toEpochDay()

    // ---------- Tarefas ----------
    fun addTask(text: String) {
        if (text.isBlank()) return
        tasks.add(0, Task(newId(), text.trim()))
        store.saveTasks(tasks)
        changed()
    }

    fun toggleTask(id: Long) {
        val i = tasks.indexOfFirst { it.id == id }
        if (i < 0) return
        tasks[i] = tasks[i].copy(done = !tasks[i].done)
        store.saveTasks(tasks)
        changed()
    }

    fun deleteTask(id: Long) {
        tasks.removeAll { it.id == id }
        store.saveTasks(tasks)
        changed()
    }

    // ---------- Notas ----------
    fun addNote(text: String) {
        if (text.isBlank()) return
        notes.add(0, Note(newId(), text.trim(), System.currentTimeMillis()))
        store.saveNotes(notes)
        changed()
    }

    fun deleteNote(id: Long) {
        notes.removeAll { it.id == id }
        store.saveNotes(notes)
        changed()
    }

    // ---------- Hábitos ----------
    fun addHabit(name: String, color: Long, icon: String = "") {
        if (name.isBlank()) return
        habits.add(Habit(newId(), name.trim(), color, emptySet(), icon.trim(), created = System.currentTimeMillis()))
        store.saveHabits(habits)
        changed()
    }

    fun toggleHabit(id: Long, day: Long = today()) {
        val i = habits.indexOfFirst { it.id == id }
        if (i < 0) return
        val h = habits[i]
        habits[i] = h.copy(days = if (day in h.days) h.days - day else h.days + day)
        store.saveHabits(habits)
        changed()
    }

    /** Check-in: marca o dia e soma mais um (✓ x 2, x 3…). */
    fun checkIn(id: Long, day: Long = today()) {
        val i = habits.indexOfFirst { it.id == id }
        if (i < 0) return
        val h = habits[i]
        val now = java.time.LocalTime.now()
        habits[i] = h.copy(
            days = h.days + day,
            counts = h.counts + (day to h.countOn(day) + 1),
            times = h.times + (day to now.hour * 60 + now.minute),
        )
        store.saveHabits(habits)
        changed()
    }

    /** Desfaz um check-in do dia. */
    fun undoCheckIn(id: Long, day: Long = today()) {
        val i = habits.indexOfFirst { it.id == id }
        if (i < 0) return
        val h = habits[i]
        val c = h.countOn(day) - 1
        habits[i] = if (c <= 0) h.copy(days = h.days - day, counts = h.counts - day) else h.copy(counts = h.counts + (day to c))
        store.saveHabits(habits)
        changed()
    }

    fun deleteHabit(id: Long) {
        habits.removeAll { it.id == id }
        store.saveHabits(habits)
        changed()
    }

    /** Maior sequência entre todos os hábitos. */
    fun bestStreak() = habits.maxOfOrNull { it.streak(today()) } ?: 0

    /** Dia em que pelo menos um hábito foi feito. */
    fun anyHabitOn(day: Long) = habits.any { it.doneOn(day) }

    private fun changed() = HubWidget.updateAll(getApplication())

    // ---------- Abrir em aba / ouvir direto (widget, atalho, bloco rápido) ----------
    val requestedTab = mutableStateOf<Int?>(null)
    val autoListen = mutableStateOf(false)

    // ---------- Lembrete diário ----------
    val reminderOn = mutableStateOf(Reminders.enabled(store))
    val reminderHour = mutableStateOf(Reminders.hour(store))
    val reminderMinute = mutableStateOf(Reminders.minute(store))

    fun setReminder(on: Boolean, hour: Int = reminderHour.value, minute: Int = reminderMinute.value) {
        reminderOn.value = on; reminderHour.value = hour; reminderMinute.value = minute
        store.putBool("remOn", on)
        store.putLong("remH", hour.toLong())
        store.putLong("remM", minute.toLong())
        Reminders.schedule(getApplication())
    }

    // ---------- Backup ----------
    fun exportJson(): String = store.exportAll()

    /** Devolve true se deu certo. */
    fun importJson(text: String): Boolean = try {
        store.importAll(text)
        tasks.clear(); tasks.addAll(store.loadTasks())
        notes.clear(); notes.addAll(store.loadNotes())
        habits.clear(); habits.addAll(store.loadHabits())
        home.value = HomeLayout.load(store)
        changed()
        true
    } catch (e: Exception) {
        false
    }

    init {
        // o Pinterest saiu do app: tira o lembrete antigo da lista
        tasks.filter { it.text.contains("Pinterest") }.forEach { deleteTask(it.id) }
    }

    /** Recarrega o que foi mudado por fora (pelo notebook, por exemplo). */
    fun reload() {
        tasks.clear(); tasks.addAll(store.loadTasks())
        notes.clear(); notes.addAll(store.loadNotes())
        habits.clear(); habits.addAll(store.loadHabits())
    }

    fun setKeepScreenOn(on: Boolean) {
        keepScreenOn.value = on
        store.putBool("keepOn", on)
    }
}
