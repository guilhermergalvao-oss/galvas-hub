package com.galvas.hub.system

import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.BatteryManager
import android.os.SystemClock
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.view.KeyEvent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.delay
import java.text.Normalizer

/** Serviço vazio: só existe para o Android liberar a leitura do que está tocando. */
class MediaListener : NotificationListenerService() {
    // com o acesso ligado: acompanha as músicas (histórico com capas)
    override fun onListenerConnected() {
        Music.start(this)
    }
}

// ===================== Bateria =====================

data class BatteryInfo(val level: Int = 0, val tempC: Float = 0f, val charging: Boolean = false)

fun parseBattery(i: Intent): BatteryInfo {
    val lvl = i.getIntExtra(BatteryManager.EXTRA_LEVEL, 0)
    val scale = i.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
    val temp = i.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) / 10f
    val st = i.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
    val charging = st == BatteryManager.BATTERY_STATUS_CHARGING || st == BatteryManager.BATTERY_STATUS_FULL
    return BatteryInfo(lvl * 100 / scale, temp, charging)
}

fun readBattery(ctx: Context): BatteryInfo =
    ctx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))?.let { parseBattery(it) } ?: BatteryInfo()

@Composable
fun rememberBattery(): BatteryInfo {
    val ctx = LocalContext.current
    var info by remember { mutableStateOf(readBattery(ctx)) }
    DisposableEffect(Unit) {
        val r = object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) { info = parseBattery(i) }
        }
        ContextCompat.registerReceiver(
            ctx, r, IntentFilter(Intent.ACTION_BATTERY_CHANGED), ContextCompat.RECEIVER_NOT_EXPORTED
        )
        onDispose { ctx.unregisterReceiver(r) }
    }
    return info
}

// ===================== Música =====================

data class NowPlaying(
    val title: String,
    val artist: String,
    val art: ImageBitmap?,
    val durationMs: Long,
    val positionMs: Long,
    val playing: Boolean,
    /** Cores tiradas da capa: [0] = cor forte (destaque), [1] = cor escura (fundo). */
    val palette: List<androidx.compose.ui.graphics.Color>? = null,
)

/** Tira da capa uma cor viva (destaque) e uma escura (fundo), para pintar a aba de música. */
fun coverPalette(b: android.graphics.Bitmap): List<androidx.compose.ui.graphics.Color> {
    val small = android.graphics.Bitmap.createScaledBitmap(b.copy(android.graphics.Bitmap.Config.ARGB_8888, false), 48, 48, true)
    val buckets = HashMap<Int, FloatArray>() // tom (36 faixas) -> [peso, somaS, somaV]
    val hsv = FloatArray(3)
    var avgR = 0L; var avgG = 0L; var avgB = 0L
    for (y in 0 until 48) for (x in 0 until 48) {
        val c = small.getPixel(x, y)
        avgR += android.graphics.Color.red(c); avgG += android.graphics.Color.green(c); avgB += android.graphics.Color.blue(c)
        android.graphics.Color.colorToHSV(c, hsv)
        if (hsv[1] < 0.2f || hsv[2] < 0.15f) continue // cinzas e pretos não contam
        val k = (hsv[0] / 10f).toInt()
        val e = buckets.getOrPut(k) { FloatArray(3) }
        val w = hsv[1] * hsv[2]
        e[0] += w; e[1] += hsv[1] * w; e[2] += hsv[2] * w
    }
    val best = buckets.maxByOrNull { it.value[0] }
    val strong = if (best != null) {
        val (w, ss, vv) = best.value.let { Triple(it[0], it[1], it[2]) }
        android.graphics.Color.HSVToColor(floatArrayOf(best.key * 10f + 5f, (ss / w).coerceIn(0.45f, 0.95f), (vv / w).coerceIn(0.7f, 1f)))
    } else {
        val n = 48 * 48
        android.graphics.Color.rgb((avgR / n).toInt(), (avgG / n).toInt(), (avgB / n).toInt())
    }
    android.graphics.Color.colorToHSV(strong, hsv)
    val dark = android.graphics.Color.HSVToColor(floatArrayOf(hsv[0], (hsv[1] * 0.8f).coerceAtMost(0.8f), 0.22f))
    return listOf(androidx.compose.ui.graphics.Color(strong), androidx.compose.ui.graphics.Color(dark))
}

class MediaState {
    var access by mutableStateOf(false)
    var now by mutableStateOf<NowPlaying?>(null)
    var volume by mutableIntStateOf(0)
    var maxVolume by mutableIntStateOf(15)
}

object MediaHub {
    fun hasAccess(ctx: Context) =
        NotificationManagerCompat.getEnabledListenerPackages(ctx).contains(ctx.packageName)

    fun openAccessSettings(ctx: Context) {
        ctx.startActivity(
            Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }

    fun controller(ctx: Context): MediaController? = try {
        val msm = ctx.getSystemService(MediaSessionManager::class.java)!!
        val list = msm.getActiveSessions(ComponentName(ctx, MediaListener::class.java))
        list.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING } ?: list.firstOrNull()
    } catch (e: SecurityException) {
        null
    }

    // Botões de mídia funcionam mesmo sem a permissão de leitura.
    private fun key(ctx: Context, code: Int) {
        val am = ctx.getSystemService(AudioManager::class.java)!!
        am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code))
        am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code))
    }

    fun togglePlay(ctx: Context) = key(ctx, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
    fun play(ctx: Context) = key(ctx, KeyEvent.KEYCODE_MEDIA_PLAY)
    fun pause(ctx: Context) = key(ctx, KeyEvent.KEYCODE_MEDIA_PAUSE)
    fun next(ctx: Context) = key(ctx, KeyEvent.KEYCODE_MEDIA_NEXT)
    fun previous(ctx: Context) = key(ctx, KeyEvent.KEYCODE_MEDIA_PREVIOUS)
    fun seek(ctx: Context, ms: Long) { controller(ctx)?.transportControls?.seekTo(ms) }

    fun setVolume(ctx: Context, v: Int) {
        val am = ctx.getSystemService(AudioManager::class.java)!!
        am.setStreamVolume(AudioManager.STREAM_MUSIC, v.coerceIn(0, am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)), 0)
    }

    fun adjustVolume(ctx: Context, up: Boolean, times: Int = 2) {
        val am = ctx.getSystemService(AudioManager::class.java)!!
        repeat(times) {
            am.adjustStreamVolume(
                AudioManager.STREAM_MUSIC,
                if (up) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER, 0
            )
        }
    }
}

@Composable
fun rememberMedia(): MediaState {
    val ctx = LocalContext.current
    val st = remember { MediaState() }
    val owner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    LaunchedEffect(owner) { owner.lifecycle.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.STARTED) {
        val am = ctx.getSystemService(AudioManager::class.java)!!
        var lastKey = ""
        var art: ImageBitmap? = null
        var palette: List<androidx.compose.ui.graphics.Color>? = null
        var artTries = 0
        while (true) {
            st.volume = am.getStreamVolume(AudioManager.STREAM_MUSIC)
            st.maxVolume = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
            st.access = MediaHub.hasAccess(ctx)
            val c = if (st.access) MediaHub.controller(ctx) else null
            val m = c?.metadata
            if (c != null && m != null) {
                val ps = c.playbackState
                val title = m.getString(MediaMetadata.METADATA_KEY_TITLE) ?: ""
                val artist = m.getString(MediaMetadata.METADATA_KEY_ARTIST)
                    ?: m.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST) ?: ""
                val key = title + artist
                if (key != lastKey) { lastKey = key; art = null; palette = null; artTries = 0 }
                // o Spotify às vezes manda a capa um pouco depois do nome: continua tentando até achar
                if (art == null && artTries < 40) {
                    artTries++
                    val bmp = m.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
                        ?: m.getBitmap(MediaMetadata.METADATA_KEY_ART)
                        ?: m.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON)
                        ?: withContext(Dispatchers.IO) {
                            val uri = m.getString(MediaMetadata.METADATA_KEY_ALBUM_ART_URI)
                                ?: m.getString(MediaMetadata.METADATA_KEY_ART_URI)
                                ?: m.getString(MediaMetadata.METADATA_KEY_DISPLAY_ICON_URI)
                            uri?.let { u ->
                                runCatching {
                                    val input = if (u.startsWith("http")) java.net.URL(u).openStream()
                                    else ctx.contentResolver.openInputStream(android.net.Uri.parse(u))
                                    input?.use { android.graphics.BitmapFactory.decodeStream(it) }
                                }.getOrNull()
                            }
                        }
                    if (bmp != null) {
                        art = bmp.asImageBitmap()
                        palette = withContext(Dispatchers.Default) { runCatching { coverPalette(bmp) }.getOrNull() }
                    }
                }
                val playing = ps?.state == PlaybackState.STATE_PLAYING
                var pos = ps?.position ?: 0L
                if (playing && ps != null) {
                    pos += ((SystemClock.elapsedRealtime() - ps.lastPositionUpdateTime) * ps.playbackSpeed).toLong()
                }
                val dur = m.getLong(MediaMetadata.METADATA_KEY_DURATION)
                if (dur > 0) pos = pos.coerceAtMost(dur)
                st.now = NowPlaying(title, artist, art, dur, pos.coerceAtLeast(0), playing, palette)
            } else {
                st.now = null
            }
            // tocando: 1x por segundo (barra de progresso); parado ou sem música: a cada 3 s
            delay(if (st.now?.playing == true) 1000 else 3000)
        }
    } }
    return st
}

// ===================== Lanterna e apps =====================

object DeviceActions {
    fun torch(ctx: Context, on: Boolean): Boolean = try {
        val cm = ctx.getSystemService(CameraManager::class.java)!!
        val id = cm.cameraIdList.firstOrNull {
            cm.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
        }
        if (id != null) { cm.setTorchMode(id, on); true } else false
    } catch (e: Exception) {
        false
    }

    /** Abre um app pelo nome falado. Devolve o nome do app aberto, ou null. */
    fun openApp(ctx: Context, name: String): String? {
        val pm = ctx.packageManager
        val query = norm(name)
        if (query.isBlank()) return null
        val all = pm.queryIntentActivities(
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0
        )
        val hit = all.firstOrNull { norm(it.loadLabel(pm).toString()) == query }
            ?: all.firstOrNull { norm(it.loadLabel(pm).toString()).contains(query) }
            ?: all.firstOrNull { query.contains(norm(it.loadLabel(pm).toString())) && it.loadLabel(pm).length > 2 }
            ?: return null
        val launch = pm.getLaunchIntentForPackage(hit.activityInfo.packageName) ?: return null
        ctx.startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        return hit.loadLabel(pm).toString()
    }
}

/** minúsculo e sem acentos: "Próxima Música" -> "proxima musica" */
fun norm(s: String): String =
    Normalizer.normalize(s, Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "").lowercase().trim()
