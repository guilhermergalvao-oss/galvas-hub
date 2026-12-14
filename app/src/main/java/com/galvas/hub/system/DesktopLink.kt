package com.galvas.hub.system

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.media.MediaMetadata
import android.media.session.PlaybackState
import android.net.ConnectivityManager
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.galvas.hub.R
import com.galvas.hub.data.Habit
import com.galvas.hub.data.Note
import com.galvas.hub.data.Store
import com.galvas.hub.data.Task
import com.galvas.hub.ui.theme.OWNER
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.concurrent.Executors
import kotlin.concurrent.thread

/**
 * Galvas Hub no notebook.
 * O celular vira um pequeno "servidor": o notebook abre a página do Hub
 * - pelo cabo: o ajudante do Windows liga a porta via adb e abre http://127.0.0.1:8765
 * - pelo Wi-Fi: o celular avisa na rede "estou aqui" e o ajudante abre http://IP-do-celular:8765 (pede o PIN uma vez)
 */
object DesktopLink {
    const val PORT = 8765
    const val BEACON_PORT = 8766

    var running by mutableStateOf(false)
    var address by mutableStateOf<String?>(null)
    var lastVia by mutableStateOf<String?>(null)     // "USB" ou "Wi-Fi"
    var clients by mutableIntStateOf(0)              // notebooks que abriram o Hub
    var migrateTick by mutableIntStateOf(0)          // muda quando um notebook conecta (dispara a animação no celular)
    var dataVersion by mutableIntStateOf(0)          // muda quando o notebook altera tarefas/hábitos/notas

    fun pin(ctx: Context): String {
        val s = Store(ctx)
        var p = s.getString("desktopPin", "")
        if (p.length != 6) { p = (100000..999999).random().toString(); s.putString("desktopPin", p) }
        return p
    }

    fun enabled(ctx: Context) = Store(ctx).getBool("desktopOn", false)

    fun setEnabled(ctx: Context, on: Boolean) {
        Store(ctx).putBool("desktopOn", on)
        val i = Intent(ctx, DesktopService::class.java)
        if (on) ContextCompat.startForegroundService(ctx, i) else ctx.stopService(i)
    }

    fun localIp(ctx: Context): String? = runCatching {
        val cm = ctx.getSystemService(ConnectivityManager::class.java) ?: return null
        val lp = cm.getLinkProperties(cm.activeNetwork) ?: return null
        lp.linkAddresses.map { it.address }.firstOrNull { it is Inet4Address && !it.isLoopbackAddress }?.hostAddress
    }.getOrNull()
}

class DesktopService : Service() {
    private var server: ServerSocket? = null
    private var beacon: Thread? = null
    @Volatile private var alive = false
    private val pool = Executors.newCachedThreadPool()
    private val seen = HashMap<String, Long>() // notebooks conectados (para a animação só na 1ª vez)

    private var weatherCache: Weather? = null
    private var weatherAt = 0L
    private var artKey = ""
    private var artBytes: ByteArray? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForegroundNow()
        if (!alive) start()
        return START_STICKY
    }

    private fun startForegroundNow() {
        val nm = getSystemService(NotificationManager::class.java)
        nm?.createNotificationChannel(NotificationChannel("notebook", "Galvas Hub no notebook", NotificationManager.IMPORTANCE_MIN))
        val n: Notification = NotificationCompat.Builder(this, "notebook")
            .setSmallIcon(R.drawable.ic_stat_hub)
            .setContentTitle("Pronto para abrir no notebook")
            .setContentText("Conecte o cabo ou use o mesmo Wi-Fi · PIN ${DesktopLink.pin(this)}")
            .setContentIntent(Launch.tabPi(this, 0))
            .setOngoing(true)
            .build()
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(81, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE)
        } else {
            startForeground(81, n)
        }
    }

    private fun start() {
        alive = true
        DesktopLink.running = true
        thread(name = "hub-server") {
            try {
                val ss = ServerSocket(DesktopLink.PORT, 50, InetAddress.getByName("0.0.0.0"))
                ss.reuseAddress = true
                server = ss
                while (alive) {
                    val sock = try { ss.accept() } catch (e: Exception) { break }
                    pool.execute { runCatching { handle(sock) }; runCatching { sock.close() } }
                }
            } catch (e: Exception) {
                DesktopLink.running = false
            }
        }
        // "Estou aqui" na rede Wi-Fi a cada 3 s (o ajudante do notebook escuta isso)
        beacon = thread(name = "hub-beacon") {
            val ds = runCatching { DatagramSocket().apply { broadcast = true } }.getOrNull() ?: return@thread
            while (alive) {
                val ip = DesktopLink.localIp(this)
                DesktopLink.address = ip?.let { "http://$it:${DesktopLink.PORT}" }
                if (ip != null) {
                    val msg = "GALVASHUB|$ip|${DesktopLink.PORT}|${Build.MODEL}".toByteArray()
                    runCatching { ds.send(DatagramPacket(msg, msg.size, InetAddress.getByName("255.255.255.255"), DesktopLink.BEACON_PORT)) }
                }
                try { Thread.sleep(3000) } catch (e: InterruptedException) { break }
            }
            ds.close()
        }
    }

    override fun onDestroy() {
        alive = false
        DesktopLink.running = false
        runCatching { server?.close() }
        beacon?.interrupt()
        pool.shutdownNow()
        super.onDestroy()
    }

    // ===================== HTTP bem simples =====================

    private class Req(val method: String, val path: String, val query: Map<String, String>, val headers: Map<String, String>, val body: String)

    private fun readReq(input: BufferedInputStream): Req? {
        val head = ByteArrayOutputStream()
        var last4 = 0
        while (true) {
            val b = input.read()
            if (b < 0) return null
            head.write(b)
            last4 = (last4 shl 8) or b
            if (last4 == 0x0D0A0D0A) break
            if (head.size() > 16_384) return null
        }
        val lines = head.toString("UTF-8").split("\r\n")
        val first = lines.first().split(" ")
        if (first.size < 2) return null
        val headers = lines.drop(1).filter { it.contains(":") }
            .associate { it.substringBefore(":").trim().lowercase() to it.substringAfter(":").trim() }
        val len = headers["content-length"]?.toIntOrNull()?.coerceIn(0, 1_000_000) ?: 0
        val body = ByteArray(len)
        var read = 0
        while (read < len) { val n = input.read(body, read, len - read); if (n < 0) break; read += n }
        val full = first[1]
        val q = full.substringAfter("?", "").split("&").filter { it.contains("=") }
            .associate { URLDecoder.decode(it.substringBefore("="), "UTF-8") to URLDecoder.decode(it.substringAfter("="), "UTF-8") }
        return Req(first[0], full.substringBefore("?"), q, headers, String(body, 0, read, Charsets.UTF_8))
    }

    private fun send(sock: Socket, code: Int, type: String, bytes: ByteArray) {
        val status = when (code) { 200 -> "OK"; 401 -> "Unauthorized"; 404 -> "Not Found"; else -> "Error" }
        val h = "HTTP/1.1 $code $status\r\nContent-Type: $type\r\nContent-Length: ${bytes.size}\r\n" +
            "Cache-Control: no-store\r\nConnection: close\r\n\r\n"
        sock.getOutputStream().apply { write(h.toByteArray()); write(bytes); flush() }
    }

    private fun json(sock: Socket, o: Any, code: Int = 200) = send(sock, code, "application/json; charset=utf-8", o.toString().toByteArray())

    private fun handle(sock: Socket) {
        sock.soTimeout = 10_000
        val req = readReq(BufferedInputStream(sock.getInputStream())) ?: return
        val loopback = sock.inetAddress.isLoopbackAddress // pelo cabo (adb) vem como local
        val authed = loopback || req.headers["x-hub-pin"] == DesktopLink.pin(this) || req.query["pin"] == DesktopLink.pin(this)

        when {
            req.path == "/" || req.path == "/index.html" -> {
                val html = assets.open("desktop/index.html").use { it.readBytes() }
                return send(sock, 200, "text/html; charset=utf-8", html)
            }
            req.path == "/api/ping" -> return json(sock, JSONObject().put("hub", true).put("owner", OWNER).put("needPin", !loopback))
            // o ajudante do Windows avisa o endereço físico (MAC) do notebook, para o botão "Ligar notebook"
            req.path == "/api/pc" -> {
                val b = runCatching { JSONObject(req.body.ifBlank { "{}" }) }.getOrDefault(JSONObject())
                val macs = b.optString("macs").split(',').map { it.trim().uppercase().replace('-', ':') }
                    .filter { Regex("^([0-9A-F]{2}:){5}[0-9A-F]{2}$").matches(it) }
                if (macs.isNotEmpty()) {
                    Store(this).putString("pcMacs", macs.joinToString(","))
                    Store(this).putString("pcName", b.optString("name").take(40))
                    Store(this).putString("pcIp", sock.inetAddress.hostAddress ?: "")
                }
                val r = JSONObject().put("ok", macs.isNotEmpty())
                // pelo cabo (confiável) o ajudante recebe o PIN, para depois funcionar também pelo Wi-Fi
                if (loopback) r.put("pin", DesktopLink.pin(this))
                return json(sock, r)
            }
            !authed -> return json(sock, JSONObject().put("error", "pin"), 401)
        }

        // primeira conexão de um notebook → animação de migração no celular
        val who = sock.inetAddress.hostAddress ?: "?"
        val now = System.currentTimeMillis()
        synchronized(seen) {
            val prev = seen[who]
            seen[who] = now
            if (prev == null || now - prev > 20_000) {
                DesktopLink.lastVia = if (loopback) "USB" else "Wi-Fi"
                DesktopLink.clients = seen.count { now - it.value < 20_000 }
                DesktopLink.migrateTick++
            }
        }

        val store = Store(this)
        val body = runCatching { JSONObject(req.body.ifBlank { "{}" }) }.getOrDefault(JSONObject())
        when (req.path) {
            "/api/state" -> json(sock, state(store, loopback))
            "/api/wallpaper" -> {
                val f = java.io.File(filesDir, "desktop_wall.jpg")
                if (f.exists()) send(sock, 200, "image/jpeg", f.readBytes()) else send(sock, 404, "text/plain", ByteArray(0))
            }
            "/api/art" -> artBytes?.let { send(sock, 200, "image/jpeg", it) } ?: send(sock, 404, "text/plain", ByteArray(0))
            "/api/task/add" -> { edit(store) { t, _, _ -> t.add(0, Task(System.currentTimeMillis(), body.optString("text").trim())) }; json(sock, JSONObject().put("ok", true)) }
            "/api/task/toggle" -> { edit(store) { t, _, _ -> val i = t.indexOfFirst { it.id == body.optLong("id") }; if (i >= 0) t[i] = t[i].copy(done = !t[i].done) }; json(sock, JSONObject().put("ok", true)) }
            "/api/task/delete" -> { edit(store) { t, _, _ -> t.removeAll { it.id == body.optLong("id") } }; json(sock, JSONObject().put("ok", true)) }
            "/api/note/add" -> { edit(store) { _, n, _ -> n.add(0, Note(System.currentTimeMillis(), body.optString("text").trim(), System.currentTimeMillis())) }; json(sock, JSONObject().put("ok", true)) }
            "/api/note/delete" -> { edit(store) { _, n, _ -> n.removeAll { it.id == body.optLong("id") } }; json(sock, JSONObject().put("ok", true)) }
            "/api/habit/toggle" -> {
                edit(store) { _, _, h ->
                    val i = h.indexOfFirst { it.id == body.optLong("id") }
                    val d = body.optLong("day", LocalDate.now().toEpochDay())
                    if (i >= 0) h[i] = h[i].copy(days = if (d in h[i].days) h[i].days - d else h[i].days + d)
                }
                json(sock, JSONObject().put("ok", true))
            }
            "/api/media" -> {
                when (body.optString("action")) {
                    "toggle" -> MediaHub.togglePlay(this)
                    "next" -> MediaHub.next(this)
                    "prev" -> MediaHub.previous(this)
                    "volume" -> MediaHub.setVolume(this, body.optInt("value"))
                }
                json(sock, JSONObject().put("ok", true))
            }
            else -> send(sock, 404, "text/plain", "nada aqui".toByteArray())
        }
    }

    /** Altera tarefas/notas/hábitos salvos e avisa o app e o widget. */
    private fun edit(store: Store, block: (MutableList<Task>, MutableList<Note>, MutableList<Habit>) -> Unit) {
        synchronized(DesktopLink) {
            val t = store.loadTasks().toMutableList()
            val n = store.loadNotes().toMutableList()
            val h = store.loadHabits().toMutableList()
            block(t, n, h)
            store.saveTasks(t.filter { it.text.isNotBlank() })
            store.saveNotes(n.filter { it.text.isNotBlank() })
            store.saveHabits(h)
        }
        DesktopLink.dataVersion++
        HubWidget.updateAll(this)
    }

    // ===================== Tudo que a tela do notebook mostra =====================

    private fun state(store: Store, usb: Boolean): JSONObject {
        val today = LocalDate.now().toEpochDay()
        val o = JSONObject()
        o.put("owner", OWNER).put("device", Build.MODEL).put("via", if (usb) "USB" else "Wi-Fi")
        o.put("version", Updater.currentName)
        o.put("wall", if (java.io.File(filesDir, "desktop_wall.jpg").exists()) store.getLong("wallV", 1) else 0L)

        val b = readBattery(this)
        o.put("battery", JSONObject().put("level", b.level).put("temp", b.tempC.toDouble()).put("charging", b.charging))

        val steps = if (store.getLong("stepDay", -1) == today) store.getLong("stepLast", 0) else 0L
        o.put("steps", steps).put("stepGoal", 10_000)

        o.put("tasks", JSONArray().apply {
            store.loadTasks().forEach { put(JSONObject().put("id", it.id).put("text", it.text).put("done", it.done)) }
        })
        o.put("notes", JSONArray().apply {
            store.loadNotes().take(12).forEach { n ->
                put(JSONObject().put("id", n.id).put("text", n.text).put("date",
                    Instant.ofEpochMilli(n.created).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("dd MMM · HH:mm", Locale("pt", "BR")))))
            }
        })
        val habits = store.loadHabits()
        o.put("streak", habits.maxOfOrNull { it.streak(today) } ?: 0)
        o.put("habits", JSONArray().apply {
            habits.forEach { h ->
                put(
                    JSONObject().put("id", h.id).put("name", h.name)
                        .put("color", String.format("#%06X", 0xFFFFFF and h.color.toInt()))
                        .put("done", h.doneOn(today)).put("streak", h.streak(today))
                        .put("week", JSONArray().apply { (6 downTo 0).forEach { put(h.doneOn(today - it)) } }),
                )
            }
        })

        // clima (guardado por 15 min)
        if (weatherCache == null || System.currentTimeMillis() - weatherAt > 15 * 60_000) {
            runBlocking { fetchWeather(this@DesktopService) }?.let { weatherCache = it; weatherAt = System.currentTimeMillis() }
        }
        weatherCache?.let { w ->
            o.put("weather", JSONObject().put("city", w.city).put("temp", w.temp).put("feels", w.feels).put("code", w.code)
                .put("text", weatherText(w.code)).put("max", w.max).put("min", w.min).put("rain", w.rainChance)
                .put("hours", JSONArray().apply { w.hours.forEach { put(JSONObject().put("h", it.hour).put("t", it.temp).put("c", it.code)) } }))
        }

        // música tocando
        MediaHub.controller(this)?.let { c ->
            val m = c.metadata
            if (m != null) {
                val title = m.getString(MediaMetadata.METADATA_KEY_TITLE) ?: ""
                val artist = m.getString(MediaMetadata.METADATA_KEY_ARTIST) ?: ""
                val ps = c.playbackState
                val playing = ps?.state == PlaybackState.STATE_PLAYING
                var pos = ps?.position ?: 0L
                if (playing && ps != null) pos += ((SystemClock.elapsedRealtime() - ps.lastPositionUpdateTime) * ps.playbackSpeed).toLong()
                val key = title + artist
                if (key != artKey) {
                    artKey = key
                    artBytes = (m.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART) ?: m.getBitmap(MediaMetadata.METADATA_KEY_ART))?.let { bmp ->
                        ByteArrayOutputStream().also { bmp.compress(Bitmap.CompressFormat.JPEG, 85, it) }.toByteArray()
                    }
                }
                o.put("media", JSONObject().put("title", title).put("artist", artist).put("playing", playing)
                    .put("pos", pos).put("dur", m.getLong(MediaMetadata.METADATA_KEY_DURATION))
                    .put("art", if (artBytes != null) key.hashCode() else JSONObject.NULL))
            }
        }
        val am = getSystemService(android.media.AudioManager::class.java)
        if (am != null) {
            o.put("volume", am.getStreamVolume(android.media.AudioManager.STREAM_MUSIC))
            o.put("volumeMax", am.getStreamMaxVolume(android.media.AudioManager.STREAM_MUSIC))
        }

        // agenda
        o.put("events", JSONArray().apply {
            Agenda.load(this@DesktopService, 3).take(5).forEach { e ->
                val z = Instant.ofEpochMilli(e.begin).atZone(ZoneId.systemDefault())
                val day = when (z.toLocalDate()) {
                    LocalDate.now() -> "Hoje"
                    LocalDate.now().plusDays(1) -> "Amanhã"
                    else -> z.format(DateTimeFormatter.ofPattern("EEE dd", Locale("pt", "BR")))
                }
                put(JSONObject().put("title", e.title).put("when", if (e.allDay) "$day · dia todo" else "$day · " + z.format(DateTimeFormatter.ofPattern("HH:mm"))))
            }
        })
        return o
    }
}
