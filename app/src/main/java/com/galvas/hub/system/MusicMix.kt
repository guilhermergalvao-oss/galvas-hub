package com.galvas.hub.system

import android.app.SearchManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.provider.MediaStore
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.content.ContextCompat
import com.galvas.hub.data.Store
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** Uma música que você já ouviu (fica no histórico, com a capa salva no celular). */
data class Track(val id: String, val title: String, val artist: String, val pkg: String, val plays: Int, val last: Long)

/** Item para mostrar na roda da barra lateral. */
data class MusicItem(val title: String, val artist: String, val art: ImageBitmap?, val track: Track)

/** O que o player avisou por último. [at] = hora do aviso, para calcular em que ponto a música está. */
data class Playing(
    val title: String, val artist: String, val uri: String, val pkg: String,
    val durationMs: Long, val positionMs: Long, val playing: Boolean, val at: Long,
) {
    val id get() = Music.idOf(title, artist)
    fun positionNow(now: Long = System.currentTimeMillis()): Long {
        val p = if (playing) positionMs + (now - at) else positionMs
        return p.coerceIn(0L, if (durationMs > 0) durationMs else Long.MAX_VALUE)
    }
}

/**
 * Sabe o que está tocando sem nenhuma permissão especial: o Spotify avisa os outros apps a cada música, se a opção
 * "Status de transmissão do dispositivo" estiver ligada nele. A capa vem da internet e fica salva no celular.
 */
object Music {
    private const val MAX = 150
    private const val SPOTIFY = "com.spotify.music"
    private val io = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var started = false
    private var coverJob: Job? = null

    val now = mutableStateOf<Playing?>(null)
    /** Muda quando o histórico ou as capas mudam (as telas se atualizam). */
    val version = mutableIntStateOf(0)

    fun idOf(title: String, artist: String) = norm("$title|$artist").hashCode().toUInt().toString(16)
    fun coverFile(ctx: Context, id: String) = File(File(ctx.filesDir, "covers").apply { mkdirs() }, "$id.jpg")
    fun coverBitmap(ctx: Context, id: String): Bitmap? = coverFile(ctx, id).takeIf { it.exists() }
        ?.let { runCatching { BitmapFactory.decodeFile(it.path) }.getOrNull() }

    /** O Spotify já avisou alguma música alguma vez? (se não, a tela ensina a ligar) */
    fun seen(ctx: Context) = Store(ctx).getBool("musicSeen", false)

    // ---------------- histórico ----------------
    fun history(ctx: Context): List<Track> = runCatching {
        val a = JSONArray(Store(ctx).getString("musicHist", "[]"))
        (0 until a.length()).map { a.getJSONObject(it).let { o ->
            Track(o.getString("id"), o.getString("t"), o.optString("a"), o.optString("p"), o.optInt("n", 1), o.optLong("l"))
        } }
    }.getOrDefault(emptyList())

    private fun saveHistory(ctx: Context, list: List<Track>) = Store(ctx).putString("musicHist", JSONArray().apply {
        list.forEach { put(JSONObject().put("id", it.id).put("t", it.title).put("a", it.artist).put("p", it.pkg).put("n", it.plays).put("l", it.last)) }
    }.toString())

    private fun record(ctx: Context, p: Playing) {
        val list = history(ctx).toMutableList()
        val i = list.indexOfFirst { it.id == p.id }
        val t = System.currentTimeMillis()
        if (i >= 0) {
            // não conta duas vezes se for a mesma música em menos de 1 minuto
            val old = list.removeAt(i)
            list.add(0, old.copy(plays = if (t - old.last > 60_000) old.plays + 1 else old.plays, last = t, pkg = p.pkg))
        } else list.add(0, Track(p.id, p.title, p.artist, p.pkg, 1, t))
        // apaga as capas das músicas que saíram do histórico
        list.drop(MAX).forEach { coverFile(ctx, it.id).delete() }
        saveHistory(ctx, list.take(MAX))
        version.intValue++
    }

    // ---------------- avisos do player ----------------
    fun start(ctx: Context) {
        if (started) return
        started = true
        val app = ctx.applicationContext
        val r = object : BroadcastReceiver() { override fun onReceive(c: Context, i: Intent) = onNotice(app, i, fresh = !isInitialStickyBroadcast) }
        val f = IntentFilter().apply {
            listOf("$SPOTIFY.metadatachanged", "$SPOTIFY.playbackstatechanged", "com.android.music.metachanged", "com.android.music.playstatechanged")
                .forEach { addAction(it) }
        }
        ContextCompat.registerReceiver(app, r, f, ContextCompat.RECEIVER_EXPORTED)
    }

    private fun Intent.num(key: String): Long? = @Suppress("DEPRECATION") (extras?.get(key) as? Number)?.toLong()

    /** Junta o aviso novo com o que já se sabia. [fresh] = false para avisos antigos guardados pelo Android. */
    fun merge(old: Playing?, i: Intent, at: Long): Playing? {
        val spotify = i.action.orEmpty().startsWith(SPOTIFY)
        val title = i.getStringExtra("track")?.takeIf { it.isNotBlank() } ?: old?.title ?: return null
        val artist = i.getStringExtra("artist") ?: if (title == old?.title) old.artist else ""
        val same = old != null && old.title == title && old.artist == artist
        // cada versão do Spotify manda a duração de um jeito: em segundos ou em milésimos
        val len = i.num("length") ?: i.num("duration")
        val dur = when { len == null || len <= 0 -> if (same) old!!.durationMs else 0L; len < 20_000 -> len * 1000; else -> len }
        val state = i.action.orEmpty().contains("state")
        val playing = if (i.hasExtra("playing")) i.getBooleanExtra("playing", false) else if (state) old?.playing ?: false else true
        val pos = i.num("playbackPosition") ?: i.num("position") ?: if (same) old!!.positionNow(at) else 0L
        return Playing(title, artist, i.getStringExtra("id") ?: if (same) old!!.uri else "",
            if (spotify) SPOTIFY else if (same) old!!.pkg else "", dur, pos, playing, at)
    }

    private fun onNotice(ctx: Context, i: Intent, fresh: Boolean) {
        val sent = i.getLongExtra("timeSent", 0L)
        val old = now.value
        val p = merge(old, i, if (sent > 0 && sent <= System.currentTimeMillis()) sent else System.currentTimeMillis()) ?: return
        now.value = p
        val s = Store(ctx)
        if (!s.getBool("musicSeen", false)) s.putBool("musicSeen", true)
        if (p.id == old?.id) return
        if (fresh || history(ctx).none { it.id == p.id }) record(ctx, p)
        if (!coverFile(ctx, p.id).exists()) {
            coverJob?.cancel()
            coverJob = io.launch { if (fetchCover(ctx, p)) version.intValue++ }
        }
    }

    // ---------------- capa ----------------
    private fun get(url: String): ByteArray? = runCatching {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 8000; c.readTimeout = 8000
        try { if (c.responseCode == 200) c.inputStream.use { it.readBytes() } else null } finally { c.disconnect() }
    }.getOrNull()

    /** Capa oficial do Spotify pelo código da música; se não der, procura pelo nome no catálogo da Apple. */
    private fun fetchCover(ctx: Context, p: Playing): Boolean {
        val enc = { v: String -> URLEncoder.encode(v, "UTF-8") }
        val url = (if (p.uri.startsWith("spotify:track:")) get("https://open.spotify.com/oembed?url=" + enc(p.uri)) else null)
            ?.let { runCatching { JSONObject(String(it)).getString("thumbnail_url") }.getOrNull() }
            ?: get("https://itunes.apple.com/search?entity=song&limit=1&country=BR&term=" + enc("${p.title} ${p.artist}"))?.let {
                runCatching { JSONObject(String(it)).getJSONArray("results").getJSONObject(0).getString("artworkUrl100").replace("100x100", "600x600") }.getOrNull()
            } ?: return false
        val b = get(url)?.let { BitmapFactory.decodeByteArray(it, 0, it.size) } ?: return false
        return runCatching {
            // grava num arquivo temporário para nunca mostrar uma capa pela metade
            val f = coverFile(ctx, p.id); val tmp = File(f.path + ".tmp")
            tmp.outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 88, it) }
            tmp.renameTo(f)
        }.getOrDefault(false)
    }

    // ---------------- roda da barra lateral ----------------
    fun wheelItems(ctx: Context): List<MusicItem> =
        history(ctx).take(30).map { MusicItem(it.title, it.artist, coverBitmap(ctx, it.id)?.asImageBitmap(), it) }

    fun play(ctx: Context, item: MusicItem) = play(ctx, item.track)

    /** Toca uma música do histórico, pedindo para o app dela (Spotify…) buscar e tocar. */
    fun play(ctx: Context, t: Track) {
        val extras = Bundle().apply {
            putString(MediaStore.EXTRA_MEDIA_FOCUS, MediaStore.Audio.Media.ENTRY_CONTENT_TYPE)
            putString(MediaStore.EXTRA_MEDIA_TITLE, t.title)
            putString(MediaStore.EXTRA_MEDIA_ARTIST, t.artist)
            putString(SearchManager.QUERY, "${t.title} ${t.artist}".trim())
        }
        val i = Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH).putExtras(extras).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (t.pkg.isNotBlank()) i.setPackage(t.pkg)
        runCatching { ctx.startActivity(i) }
    }

    fun openSpotify(ctx: Context) {
        val i = ctx.packageManager.getLaunchIntentForPackage(SPOTIFY) ?: Intent(Intent.ACTION_VIEW, Uri.parse("https://open.spotify.com"))
        runCatching { ctx.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }
}
