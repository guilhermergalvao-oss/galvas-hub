package com.galvas.hub.system

import android.app.SearchManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.galvas.hub.data.Store
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** Uma música que você já ouviu (fica no histórico, com a capa salva no celular). */
data class Track(val id: String, val title: String, val artist: String, val pkg: String, val plays: Int, val last: Long)

/** Item para mostrar (roda da barra lateral / carrossel do Mix). [queueId] = posição na fila do player, se veio de lá. */
data class MusicItem(val title: String, val artist: String, val art: ImageBitmap?, val track: Track?, val queueId: Long? = null)

/**
 * Acompanha o que toca (Spotify, YouTube Music…): guarda o histórico com as capas,
 * lê a fila do player e faz o Mix tocar uma música atrás da outra.
 * Funciona enquanto o "Acesso a notificações" do Galvas Hub estiver ligado.
 */
object Music {
    private const val MAX = 150
    private val main = Handler(Looper.getMainLooper())
    private val callbacks = HashMap<MediaController, MediaController.Callback>()
    private var started = false
    /** Muda quando o histórico muda (as telas se atualizam). */
    val version = mutableIntStateOf(0)

    fun idOf(title: String, artist: String) = norm("$title|$artist").hashCode().toUInt().toString(16)
    private fun coverFile(ctx: Context, id: String) = File(File(ctx.filesDir, "covers").apply { mkdirs() }, "$id.jpg")

    fun cover(ctx: Context, t: Track): ImageBitmap? = coverFile(ctx, t.id).takeIf { it.exists() }
        ?.let { runCatching { BitmapFactory.decodeFile(it.path)?.asImageBitmap() }.getOrNull() }

    // ---------------- histórico ----------------
    fun history(ctx: Context): List<Track> {
        val a = JSONArray(Store(ctx).getString("musicHist", "[]"))
        return (0 until a.length()).map { a.getJSONObject(it).let { o ->
            Track(o.getString("id"), o.getString("t"), o.optString("a"), o.optString("p"), o.optInt("n", 1), o.optLong("l"))
        } }
    }

    private fun saveHistory(ctx: Context, list: List<Track>) = Store(ctx).putString("musicHist", JSONArray().apply {
        list.forEach { put(JSONObject().put("id", it.id).put("t", it.title).put("a", it.artist).put("p", it.pkg).put("n", it.plays).put("l", it.last)) }
    }.toString())

    private fun record(ctx: Context, title: String, artist: String, pkg: String, art: Bitmap?) {
        if (title.isBlank()) return
        val id = idOf(title, artist)
        val list = history(ctx).toMutableList()
        val i = list.indexOfFirst { it.id == id }
        val now = System.currentTimeMillis()
        if (i >= 0) {
            // não conta duas vezes se for a mesma música em menos de 1 minuto
            val t = list.removeAt(i)
            list.add(0, t.copy(plays = if (now - t.last > 60_000) t.plays + 1 else t.plays, last = now, pkg = pkg))
        } else list.add(0, Track(id, title, artist, pkg, 1, now))
        // apaga as capas das músicas que saíram do histórico
        list.drop(MAX).forEach { coverFile(ctx, it.id).delete() }
        saveHistory(ctx, list.take(MAX))
        if (art != null) runCatching {
            val f = coverFile(ctx, id)
            if (!f.exists()) {
                val s = 320f / maxOf(art.width, art.height)
                val b = if (s < 1f) Bitmap.createScaledBitmap(art, (art.width * s).toInt(), (art.height * s).toInt(), true) else art
                f.outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 86, it) }
            }
        }
        version.intValue++
    }

    // ---------------- acompanhar o player ----------------
    /** Chamado quando o acesso a notificações liga. */
    fun start(ctx: Context) {
        if (started) return
        val app = ctx.applicationContext
        val msm = app.getSystemService(MediaSessionManager::class.java) ?: return
        val comp = ComponentName(app, MediaListener::class.java)
        val onChange = MediaSessionManager.OnActiveSessionsChangedListener { list -> attach(app, list ?: emptyList()) }
        runCatching {
            msm.addOnActiveSessionsChangedListener(onChange, comp, main)
            attach(app, msm.getActiveSessions(comp))
            started = true
        }
    }

    private fun attach(ctx: Context, list: List<MediaController>) {
        callbacks.keys.filter { c -> list.none { it.sessionToken == c.sessionToken } }.forEach { c ->
            callbacks.remove(c)?.let { runCatching { c.unregisterCallback(it) } }
        }
        list.forEach { c ->
            if (callbacks.keys.any { it.sessionToken == c.sessionToken }) return@forEach
            val cb = object : MediaController.Callback() {
                override fun onMetadataChanged(m: MediaMetadata?) { onMeta(ctx, c, m) }
                override fun onPlaybackStateChanged(state: PlaybackState?) {
                    if (state?.state == PlaybackState.STATE_PLAYING) onMeta(ctx, c, c.metadata)
                }
            }
            runCatching { c.registerCallback(cb, main); callbacks[c] = cb }
            onMeta(ctx, c, c.metadata)
        }
    }

    private var lastKey = ""
    private fun onMeta(ctx: Context, c: MediaController, m: MediaMetadata?) {
        m ?: return
        val title = m.getString(MediaMetadata.METADATA_KEY_TITLE) ?: return
        val artist = m.getString(MediaMetadata.METADATA_KEY_ARTIST) ?: m.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST) ?: ""
        val art = m.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART) ?: m.getBitmap(MediaMetadata.METADATA_KEY_ART)
        val key = "$title|$artist"
        val playing = c.playbackState?.state == PlaybackState.STATE_PLAYING
        if (key != lastKey && playing) { lastKey = key; record(ctx, title, artist, c.packageName, art) }
        else if (art != null && !coverFile(ctx, idOf(title, artist)).exists() && history(ctx).any { it.id == idOf(title, artist) }) {
            record(ctx, title, artist, c.packageName, art) // a capa chegou depois do nome
        }
    }

    // ---------------- fila do player e tocar ----------------
    /** Próximas músicas da fila do player (o Spotify costuma mostrar). */
    fun queue(ctx: Context): List<MusicItem> {
        val c = MediaHub.controller(ctx) ?: return emptyList()
        val q = runCatching { c.queue }.getOrNull() ?: return emptyList()
        return q.take(40).map { item ->
            val d = item.description
            MusicItem(d.title?.toString() ?: "", d.subtitle?.toString() ?: "", d.iconBitmap?.asImageBitmap(), null, item.queueId)
        }.filter { it.title.isNotBlank() }
    }

    /** Para a roda da barra lateral: a fila do player, ou o seu histórico se não tiver fila. */
    fun wheelItems(ctx: Context): List<MusicItem> {
        val hist = history(ctx)
        val q = queue(ctx).map { qi ->
            if (qi.art != null) qi else qi.copy(art = hist.firstOrNull { it.id == idOf(qi.title, qi.artist) }?.let { cover(ctx, it) })
        }
        if (q.size >= 3) return q
        return hist.take(30).map { MusicItem(it.title, it.artist, cover(ctx, it), it) }
    }

    fun play(ctx: Context, item: MusicItem) {
        if (item.queueId != null) {
            MediaHub.controller(ctx)?.transportControls?.skipToQueueItem(item.queueId); return
        }
        item.track?.let { play(ctx, it) }
    }

    /** Toca uma música do histórico, pedindo para o app dela (Spotify…) buscar e tocar. */
    fun play(ctx: Context, t: Track) {
        val query = "${t.title} ${t.artist}".trim()
        val extras = Bundle().apply {
            putString(MediaStore.EXTRA_MEDIA_FOCUS, MediaStore.Audio.Media.ENTRY_CONTENT_TYPE)
            putString(MediaStore.EXTRA_MEDIA_TITLE, t.title)
            putString(MediaStore.EXTRA_MEDIA_ARTIST, t.artist)
            putString(SearchManager.QUERY, query)
        }
        // 1) pelo controle do próprio player, se ele estiver aberto (não troca de tela)
        val c = runCatching {
            ctx.getSystemService(MediaSessionManager::class.java)!!.getActiveSessions(ComponentName(ctx, MediaListener::class.java))
        }.getOrNull()?.firstOrNull { it.packageName == t.pkg } ?: MediaHub.controller(ctx)
        if (c != null && (t.pkg.isBlank() || c.packageName == t.pkg)) {
            runCatching { c.transportControls.playFromSearch(query, extras); return }
        }
        // 2) pedindo para o app tocar a busca
        val i = Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH).putExtras(extras).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (t.pkg.isNotBlank()) i.setPackage(t.pkg)
        runCatching { ctx.startActivity(i) }
    }
}

