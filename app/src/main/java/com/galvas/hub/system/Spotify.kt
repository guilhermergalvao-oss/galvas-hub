package com.galvas.hub.system

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Base64
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import com.galvas.hub.data.Store
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest
import java.security.SecureRandom

/** Uma música curtida no Spotify. */
data class SpTrack(val id: String, val uri: String, val name: String, val artist: String, val image: String, val thumb: String)

/**
 * Ligação oficial com a sua conta do Spotify (Web API, nível "Personal", precisa de Premium).
 * Lê as Músicas Curtidas e cria a playlist "Mix Galvas" com as músicas exatas.
 * O login é feito no site do Spotify (o app nunca vê a sua senha).
 */
object Spotify {
    const val REDIRECT = "galvashub://spotify"
    const val PLAYLIST_NAME = "Mix Galvas"
    private const val SCOPES = "user-library-read playlist-read-private playlist-modify-private playlist-modify-public " +
        "user-read-playback-state user-modify-playback-state"

    /** Muda quando conecta/desconecta ou quando as curtidas são atualizadas. */
    val version = mutableIntStateOf(0)
    val status = mutableStateOf("")

    fun clientId(ctx: Context) = Store(ctx).getString("spClientId", "")
    fun connected(ctx: Context) = Store(ctx).getString("spRefresh", "").isNotBlank()

    // ---------------- login (PKCE) ----------------
    fun login(ctx: Context, clientId: String) {
        val s = Store(ctx)
        s.putString("spClientId", clientId.trim())
        val bytes = ByteArray(48).also { SecureRandom().nextBytes(it) }
        val verifier = Base64.encodeToString(bytes, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
        val challenge = Base64.encodeToString(MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray()),
            Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
        s.putString("spVerifier", verifier)
        val url = "https://accounts.spotify.com/authorize?response_type=code" +
            "&client_id=${enc(clientId.trim())}&redirect_uri=${enc(REDIRECT)}&scope=${enc(SCOPES)}" +
            "&code_challenge_method=S256&code_challenge=$challenge"
        ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    /** O Spotify voltou para o app depois do login. */
    suspend fun handleRedirect(ctx: Context, uri: Uri): Boolean = withContext(Dispatchers.IO) {
        val code = uri.getQueryParameter("code")
        if (code == null) { status.value = "O login no Spotify foi cancelado."; return@withContext false }
        val s = Store(ctx)
        val form = "grant_type=authorization_code&code=${enc(code)}&redirect_uri=${enc(REDIRECT)}" +
            "&client_id=${enc(clientId(ctx))}&code_verifier=${enc(s.getString("spVerifier", ""))}"
        val ok = token(s, form)
        status.value = if (ok) "Spotify conectado!" else "Não consegui terminar o login. Confira o Client ID e o Redirect URI."
        if (ok) version.intValue++
        ok
    }

    fun logout(ctx: Context) {
        val s = Store(ctx)
        listOf("spAccess", "spRefresh", "spLiked", "spMixPlaylist").forEach { s.putString(it, "") }
        s.putLong("spExpires", 0)
        version.intValue++
    }

    private fun token(s: Store, form: String): Boolean = runCatching {
        val c = (URL("https://accounts.spotify.com/api/token").openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"; doOutput = true; connectTimeout = 10_000; readTimeout = 15_000
            setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
        }
        c.outputStream.use { it.write(form.toByteArray()) }
        if (c.responseCode != 200) return@runCatching false
        val o = JSONObject(c.inputStream.bufferedReader().readText())
        s.putString("spAccess", o.getString("access_token"))
        o.optString("refresh_token").takeIf { it.isNotBlank() }?.let { s.putString("spRefresh", it) }
        s.putLong("spExpires", System.currentTimeMillis() + o.optLong("expires_in", 3600) * 1000 - 60_000)
        true
    }.getOrDefault(false)

    private fun access(ctx: Context): String? {
        val s = Store(ctx)
        if (System.currentTimeMillis() > s.getLong("spExpires", 0)) {
            val rt = s.getString("spRefresh", "").ifBlank { return null }
            if (!token(s, "grant_type=refresh_token&refresh_token=${enc(rt)}&client_id=${enc(clientId(ctx))}")) return null
        }
        return s.getString("spAccess", "").ifBlank { null }
    }

    private data class Res(val code: Int, val body: String)

    private fun api(ctx: Context, method: String, path: String, body: JSONObject? = null): Res {
        val tok = access(ctx) ?: return Res(401, "")
        return runCatching {
            val c = (URL("https://api.spotify.com/v1$path").openConnection() as HttpURLConnection).apply {
                requestMethod = method; connectTimeout = 10_000; readTimeout = 20_000
                setRequestProperty("Authorization", "Bearer $tok")
                if (body != null) { doOutput = true; setRequestProperty("Content-Type", "application/json") }
            }
            if (body != null) c.outputStream.use { it.write(body.toString().toByteArray()) }
            val code = c.responseCode
            val text = (if (code in 200..299) c.inputStream else c.errorStream)?.bufferedReader()?.use { it.readText() } ?: ""
            Res(code, text)
        }.getOrDefault(Res(-1, ""))
    }

    // ---------------- músicas curtidas ----------------
    /** Curtidas salvas no celular (abre rápido; atualiza em segundo plano). */
    fun cachedLiked(ctx: Context): List<SpTrack> = runCatching {
        val a = JSONArray(Store(ctx).getString("spLiked", "[]"))
        (0 until a.length()).map { a.getJSONObject(it).let { o ->
            SpTrack(o.getString("id"), o.getString("u"), o.getString("n"), o.optString("a"), o.optString("i"), o.optString("t"))
        } }
    }.getOrDefault(emptyList())

    /** Busca as curtidas no Spotify (até [max] músicas, das mais recentes). */
    suspend fun refreshLiked(ctx: Context, max: Int = 1000): Boolean = withContext(Dispatchers.IO) {
        val out = mutableListOf<SpTrack>()
        var offset = 0
        while (offset < max) {
            val r = api(ctx, "GET", "/me/tracks?limit=50&offset=$offset")
            if (r.code != 200) {
                if (out.isEmpty()) { status.value = if (r.code == 401 || r.code == 403) "O Spotify recusou o acesso. Conecte de novo." else "Não consegui ler suas curtidas agora."; return@withContext false }
                break
            }
            val items = JSONObject(r.body).optJSONArray("items") ?: break
            for (k in 0 until items.length()) {
                val t = items.getJSONObject(k).optJSONObject("track") ?: continue
                val imgs = t.optJSONObject("album")?.optJSONArray("images")
                // as imagens vêm da maior para a menor (640, 300, 64)
                val big = imgs?.let { (0 until it.length()).map { j -> it.getJSONObject(j) } } ?: emptyList()
                val mid = big.firstOrNull { it.optInt("width") in 200..400 } ?: big.firstOrNull()
                val small = big.lastOrNull()
                val artists = t.optJSONArray("artists")?.let { a -> (0 until a.length()).joinToString(", ") { a.getJSONObject(it).optString("name") } } ?: ""
                out += SpTrack(t.getString("id"), t.getString("uri"), t.optString("name"), artists, mid?.optString("url") ?: "", small?.optString("url") ?: "")
            }
            if (items.length() < 50) break
            offset += 50
        }
        Store(ctx).putString("spLiked", JSONArray().apply {
            out.forEach { put(JSONObject().put("id", it.id).put("u", it.uri).put("n", it.name).put("a", it.artist).put("i", it.image).put("t", it.thumb)) }
        }.toString())
        version.intValue++
        true
    }

    // ---------------- playlist "Mix Galvas" ----------------
    /**
     * Coloca as músicas escolhidas na playlist "Mix Galvas" (cria se não existir) e abre no Spotify.
     * Lá, é só tocar em "Mix" uma vez para as músicas se misturarem uma na outra.
     */
    suspend fun makeMix(ctx: Context, tracks: List<SpTrack>): String = withContext(Dispatchers.IO) {
        if (tracks.isEmpty()) return@withContext "Escolha algumas músicas primeiro."
        val s = Store(ctx)
        val uris = tracks.map { it.uri }
        var id = s.getString("spMixPlaylist", "")
        // tenta trocar as músicas da playlist que já existe (mantém o Mix que você ativou nela)
        var ok = false
        if (id.isNotBlank()) {
            val r = api(ctx, "PUT", "/playlists/$id/items", JSONObject().put("uris", JSONArray(uris.take(100))))
            ok = r.code in 200..299
            if (ok && uris.size > 100) addItems(ctx, id, uris.drop(100))
        }
        if (!ok) {
            val r = api(ctx, "POST", "/me/playlists", JSONObject().put("name", PLAYLIST_NAME).put("public", false)
                .put("description", "Feito pelo Galvas Hub com as suas curtidas"))
            if (r.code !in 200..299) return@withContext "Não consegui criar a playlist no Spotify (erro ${r.code})."
            id = JSONObject(r.body).getString("id")
            s.putString("spMixPlaylist", id)
            if (!addItems(ctx, id, uris)) return@withContext "Criei a playlist, mas não consegui colocar as músicas."
        }
        // abre a playlist no app do Spotify
        runCatching {
            ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("spotify:playlist:$id"))
                .setPackage("com.spotify.music").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }.onFailure {
            ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://open.spotify.com/playlist/$id")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
        "Pronto! A playlist \"$PLAYLIST_NAME\" tem ${tracks.size} músicas. No Spotify, toque em Mix para misturar."
    }

    private fun addItems(ctx: Context, id: String, uris: List<String>): Boolean =
        uris.chunked(100).all { part -> api(ctx, "POST", "/playlists/$id/items", JSONObject().put("uris", JSONArray(part))).code in 200..299 }

    /** Toca uma música exata no Spotify (sem cair em versão ao vivo/remix). */
    fun play(ctx: Context, t: SpTrack) {
        runCatching {
            ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(t.uri)).setPackage("com.spotify.music").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")
}
