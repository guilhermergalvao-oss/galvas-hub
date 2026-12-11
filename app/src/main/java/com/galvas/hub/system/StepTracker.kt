package com.galvas.hub.system

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import com.galvas.hub.data.Store
import java.time.LocalDate

/**
 * Conta os passos do dia usando o sensor de passos do celular.
 * Alguns aparelhos mais simples não têm esse sensor — aí o app mostra "indisponível".
 */
class StepTracker(ctx: Context, private val store: Store) : SensorEventListener {
    private val appCtx = ctx.applicationContext
    val steps = mutableIntStateOf(store.getLong("stepLast", 0).toInt().takeIf {
        store.getLong("stepDay", -1) == LocalDate.now().toEpochDay()
    } ?: 0)
    val available = mutableStateOf(true)

    private val sm = ctx.getSystemService(SensorManager::class.java)!!
    private val sensor: Sensor? = sm.getDefaultSensor(Sensor.TYPE_STEP_COUNTER)

    fun start() {
        if (sensor == null) { available.value = false; return }
        try {
            available.value = sm.registerListener(this, sensor, SensorManager.SENSOR_DELAY_UI)
        } catch (e: SecurityException) {
            available.value = false
        }
    }

    fun stop() { sm.unregisterListener(this) }

    override fun onSensorChanged(e: SensorEvent) {
        val total = e.values[0].toLong()
        val today = LocalDate.now().toEpochDay()
        val day = store.getLong("stepDay", -1)
        var base = store.getLong("stepBase", Long.MIN_VALUE)
        val last = store.getLong("stepLast", 0)

        if (day != today || base == Long.MIN_VALUE) {
            // guarda o total do dia anterior no histórico (para o gráfico da semana)
            if (day >= 0 && day != today) saveHistory(day, last)
            base = total // novo dia: começa a contar daqui
            store.putLong("stepDay", today)
        } else if (total - base < last) {
            base = total - last // celular reiniciou: mantém o que já tinha
        }
        store.putLong("stepBase", base)
        val now = (total - base).coerceAtLeast(0)
        store.putLong("stepLast", now)
        if (now.toInt() / 100 != steps.intValue / 100) HubWidget.updateAll(appCtx)
        steps.intValue = now.toInt()
    }

    private fun saveHistory(day: Long, steps: Long) {
        val o = org.json.JSONObject(store.getString("stepHist", "{}"))
        o.put(day.toString(), steps)
        // mantém só os últimos 60 dias
        val keys = o.keys().asSequence().toList().sortedBy { it.toLong() }
        keys.dropLast(60).forEach { o.remove(it) }
        store.putString("stepHist", o.toString())
    }

    /** Passos por dia (dia em epochDay -> passos), incluindo hoje. */
    fun history(): Map<Long, Int> {
        val o = org.json.JSONObject(store.getString("stepHist", "{}"))
        val m = o.keys().asSequence().associate { it.toLong() to o.getInt(it) }.toMutableMap()
        m[LocalDate.now().toEpochDay()] = steps.intValue
        return m
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
}
