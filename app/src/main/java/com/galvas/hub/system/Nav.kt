package com.galvas.hub.system

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Looper
import android.speech.tts.TextToSpeech
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import com.galvas.hub.data.Store
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale
import kotlin.math.*

/**
 * Navegação própria, sem Google Maps:
 * - busca de endereço: Nominatim (OpenStreetMap)
 * - rota curva a curva: OSRM (servidor público e gratuito, feito para uso leve)
 * - posição: GPS do próprio celular
 */
data class LatLng(val lat: Double, val lon: Double)
data class Place(val name: String, val detail: String, val pos: LatLng)

data class NavStep(
    val type: String,
    val modifier: String,
    val name: String,
    val exit: Int,
    val pos: LatLng,
    var routeIdx: Int = 0,
)

data class NavStatus(
    val toNextM: Double,      // metros até a próxima manobra
    val step: NavStep,        // próxima manobra
    val remainingM: Double,   // metros até o destino
    val remainingS: Double,   // segundos até o destino
    val progress: Float,      // 0..1 da viagem
    val offRoute: Boolean,
)

private const val UA = "GalvasHub/1.0 (app pessoal)"

private fun dist(a: LatLng, b: LatLng): Double {
    val r = 6371000.0
    val dLat = Math.toRadians(b.lat - a.lat)
    val dLon = Math.toRadians(b.lon - a.lon)
    val h = sin(dLat / 2).pow(2) + cos(Math.toRadians(a.lat)) * cos(Math.toRadians(b.lat)) * sin(dLon / 2).pow(2)
    return 2 * r * asin(sqrt(h))
}

private fun get(url: String): String {
    val con = (URL(url).openConnection() as HttpURLConnection).apply {
        connectTimeout = 10_000
        readTimeout = 15_000
        setRequestProperty("User-Agent", UA)
        setRequestProperty("Accept-Language", "pt-BR")
    }
    return con.inputStream.bufferedReader().use { it.readText() }.also { con.disconnect() }
}

/** Texto da manobra em português. */
fun stepText(s: NavStep): String = when (s.type) {
    "arrive" -> "Você chegou ao destino"
    "depart" -> "Siga" + if (s.name.isNotBlank()) " pela ${s.name}" else " em frente"
    "roundabout", "rotary" -> "Na rotatória, pegue a ${s.exit.coerceAtLeast(1)}ª saída"
    "exit roundabout", "exit rotary" -> "Saia da rotatória"
    "off ramp" -> "Pegue a saída" + if (s.modifier.contains("left")) " à esquerda" else " à direita"
    "on ramp" -> "Entre na via" + if (s.name.isNotBlank()) " ${s.name}" else ""
    "fork" -> "Na bifurcação, mantenha-se " + if (s.modifier.contains("left")) "à esquerda" else "à direita"
    "merge" -> "Entre na via" + if (s.name.isNotBlank()) " ${s.name}" else ""
    else -> when (s.modifier) {
        "uturn" -> "Faça o retorno"
        "sharp right" -> "Vire bem à direita"
        "right" -> "Vire à direita"
        "slight right" -> "Mantenha-se à direita"
        "sharp left" -> "Vire bem à esquerda"
        "left" -> "Vire à esquerda"
        "slight left" -> "Mantenha-se à esquerda"
        else -> "Siga em frente"
    } + if (s.name.isNotBlank() && s.type != "continue") " na ${s.name}" else ""
}

/** Etiqueta verde (estilo "Exit 33"). */
fun stepLabel(s: NavStep): String = when (s.type) {
    "roundabout", "rotary" -> "${s.exit.coerceAtLeast(1)}ª saída"
    "arrive" -> "Destino"
    else -> s.name.ifBlank { "Siga" }
}

fun fmtDist(m: Double): Pair<String, String> = when {
    m >= 1000 -> String.format(Locale("pt", "BR"), "%.1f", m / 1000) to "km"
    m >= 100 -> (Math.round(m / 10) * 10).toString() to "m"
    else -> Math.round(m).toString() to "m"
}

class NavEngine(private val ctx: Context) : TextToSpeech.OnInitListener {
    private val store = Store(ctx)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val lm = ctx.getSystemService(LocationManager::class.java)
    private val tts = TextToSpeech(ctx.applicationContext, this)

    var results by mutableStateOf<List<Place>>(emptyList())
    var searching by mutableStateOf(false)
    var error by mutableStateOf<String?>(null)
    var destination by mutableStateOf<Place?>(null)
    var status by mutableStateOf<NavStatus?>(null)
    var active by mutableStateOf(false)
    var arrived by mutableStateOf(false)
    var voiceOn by mutableStateOf(store.getBool("navVoice", true))
    var here by mutableStateOf<LatLng?>(null)
    private var goFirst = false

    /** Usado pelo assistente: "me leva para …" — busca e já começa com o primeiro resultado. */
    fun go(q: String) { goFirst = true; search(q) }

    private var route: List<LatLng> = emptyList()
    private var cum: DoubleArray = DoubleArray(0) // distância acumulada ao longo da rota
    private var steps: List<NavStep> = emptyList()
    private var totalS = 0.0
    private var offCount = 0
    private var lastReroute = 0L
    private val spoken = HashSet<String>()

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) tts.language = Locale("pt", "BR")
    }

    fun hasPermission() =
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

    fun setVoice(on: Boolean) { voiceOn = on; store.putBool("navVoice", on) }

    fun recent(): List<Place> {
        val a = JSONArray(store.getString("navRecent", "[]"))
        return (0 until a.length()).map {
            val o = a.getJSONObject(it)
            Place(o.getString("n"), o.optString("d"), LatLng(o.getDouble("la"), o.getDouble("lo")))
        }
    }

    private fun addRecent(p: Place) {
        val list = (listOf(p) + recent().filter { it.name != p.name }).take(6)
        store.putString("navRecent", JSONArray().apply {
            list.forEach { put(JSONObject().put("n", it.name).put("d", it.detail).put("la", it.pos.lat).put("lo", it.pos.lon)) }
        }.toString())
    }

    @SuppressLint("MissingPermission")
    private fun lastKnown(): LatLng? {
        if (!hasPermission() || lm == null) return here
        return listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER, LocationManager.PASSIVE_PROVIDER)
            .mapNotNull { runCatching { lm.getLastKnownLocation(it) }.getOrNull() }
            .maxByOrNull { it.time }?.let { LatLng(it.latitude, it.longitude) } ?: here
    }

    /** Procura um endereço ou lugar (perto de você, se souber onde você está). */
    fun search(q: String) {
        if (q.isBlank()) return
        searching = true; error = null
        scope.launch {
            val me = lastKnown()
            val res = withContext(Dispatchers.IO) {
                runCatching {
                    var url = "https://nominatim.openstreetmap.org/search?format=jsonv2&limit=6&countrycodes=br&q=" +
                        URLEncoder.encode(q, "UTF-8")
                    if (me != null) {
                        val d = 1.5 // ~150 km em volta, só para priorizar resultados próximos
                        url += "&viewbox=${me.lon - d},${me.lat + d},${me.lon + d},${me.lat - d}"
                    }
                    val a = JSONArray(get(url))
                    (0 until a.length()).map {
                        val o = a.getJSONObject(it)
                        val full = o.getString("display_name")
                        Place(
                            o.optString("name").ifBlank { full.substringBefore(",") },
                            full.substringAfter(", ", "").take(80),
                            LatLng(o.getString("lat").toDouble(), o.getString("lon").toDouble()),
                        )
                    }
                }.getOrNull()
            }
            searching = false
            if (res == null) error = "Sem internet ou busca indisponível."
            else if (res.isEmpty()) error = "Nada encontrado. Tente com o nome da cidade junto."
            results = res ?: emptyList()
            if (goFirst) { goFirst = false; res?.firstOrNull()?.let { start(it) } }
        }
    }

    /** Começa a navegar até o lugar. */
    fun start(p: Place) {
        if (!hasPermission()) { error = "Permita a localização para navegar."; return }
        destination = p; arrived = false; error = null; spoken.clear()
        addRecent(p)
        results = emptyList()
        startGps()
        val from = lastKnown()
        if (from == null) { error = "Esperando o sinal do GPS…"; active = true; return }
        active = true
        fetchRoute(from, p.pos)
    }

    fun stop() {
        active = false; status = null; destination = null; route = emptyList(); steps = emptyList()
        runCatching { lm?.removeUpdates(listener) }
        tts.stop()
    }

    private fun fetchRoute(from: LatLng, to: LatLng) {
        lastReroute = System.currentTimeMillis()
        scope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    val j = JSONObject(
                        get(
                            "https://router.project-osrm.org/route/v1/driving/" +
                                "${from.lon},${from.lat};${to.lon},${to.lat}?overview=full&geometries=geojson&steps=true",
                        ),
                    )
                    if (j.optString("code") != "Ok") return@runCatching false
                    val r = j.getJSONArray("routes").getJSONObject(0)
                    val coords = r.getJSONObject("geometry").getJSONArray("coordinates")
                    val pts = (0 until coords.length()).map { val c = coords.getJSONArray(it); LatLng(c.getDouble(1), c.getDouble(0)) }
                    val c = DoubleArray(pts.size)
                    for (i in 1 until pts.size) c[i] = c[i - 1] + dist(pts[i - 1], pts[i])
                    val st = r.getJSONArray("legs").getJSONObject(0).getJSONArray("steps")
                    val list = (0 until st.length()).map {
                        val s = st.getJSONObject(it)
                        val m = s.getJSONObject("maneuver")
                        val loc = m.getJSONArray("location")
                        NavStep(
                            type = m.optString("type"),
                            modifier = m.optString("modifier", "straight"),
                            name = s.optString("ref").ifBlank { s.optString("name") },
                            exit = m.optInt("exit", 0),
                            pos = LatLng(loc.getDouble(1), loc.getDouble(0)),
                        )
                    }
                    // posição de cada manobra ao longo da rota
                    var from0 = 0
                    list.forEach { s ->
                        var best = from0
                        var bd = Double.MAX_VALUE
                        for (i in from0 until pts.size) {
                            val d = dist(pts[i], s.pos)
                            if (d < bd) { bd = d; best = i }
                            if (d > bd + 2000) break
                        }
                        s.routeIdx = best; from0 = best
                    }
                    route = pts; cum = c; steps = list; totalS = r.getDouble("duration")
                    true
                }.getOrDefault(false)
            }
            if (!ok) error = "Não consegui calcular a rota (sem internet ou servidor ocupado)."
            else { error = null; here?.let { update(it) } }
        }
    }

    private val listener = object : LocationListener {
        override fun onLocationChanged(loc: Location) {
            val p = LatLng(loc.latitude, loc.longitude)
            here = p
            if (!active) return
            if (route.isEmpty()) {
                destination?.let { if (System.currentTimeMillis() - lastReroute > 5000) fetchRoute(p, it.pos) }
                return
            }
            update(p)
        }
        override fun onProviderEnabled(provider: String) {}
        override fun onProviderDisabled(provider: String) {}
        @Deprecated("Deprecated in Java")
        override fun onStatusChanged(provider: String?, status: Int, extras: android.os.Bundle?) {}
    }

    @SuppressLint("MissingPermission")
    private fun startGps() {
        if (!hasPermission() || lm == null) return
        runCatching { lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000L, 2f, listener, Looper.getMainLooper()) }
        runCatching { lm.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, 3000L, 5f, listener, Looper.getMainLooper()) }
    }

    private fun update(p: LatLng) {
        if (route.size < 2 || steps.isEmpty()) return
        // ponto da rota mais perto de você
        var idx = 0
        var bd = Double.MAX_VALUE
        for (i in route.indices) { val d = dist(route[i], p); if (d < bd) { bd = d; idx = i } }
        val total = cum.last().coerceAtLeast(1.0)
        val remaining = (total - cum[idx]) + bd
        val next = steps.firstOrNull { it.routeIdx > idx } ?: steps.last()
        val toNext = (cum[next.routeIdx] - cum[idx]).coerceAtLeast(0.0) + bd
        val off = bd > 60
        offCount = if (off) offCount + 1 else 0

        status = NavStatus(toNext, next, remaining, totalS * (remaining / total), (1 - remaining / total).toFloat().coerceIn(0f, 1f), off)

        if (remaining < 30) {
            arrived = true; speak("Você chegou ao destino.", "arrive"); stop(); return
        }
        // recalcula se você saiu da rota
        if (offCount >= 3 && System.currentTimeMillis() - lastReroute > 20_000) {
            speak("Recalculando a rota.", "reroute-${System.currentTimeMillis() / 20_000}")
            destination?.let { fetchRoute(p, it.pos) }
            offCount = 0
        }
        // avisos de voz
        val key = "${next.routeIdx}"
        when {
            toNext in 250.0..600.0 -> speak("Em ${fmtDist(toNext).let { "${it.first} ${if (it.second == "km") "quilômetros" else "metros"}" }}, ${stepText(next)}.", "$key-far")
            toNext < 60 -> speak("${stepText(next)}.", "$key-now")
        }
    }

    private fun speak(text: String, key: String) {
        if (!voiceOn || !spoken.add(key)) return
        tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, key)
    }
}
