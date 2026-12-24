package com.galvas.hub.system

import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.os.BatteryManager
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
import androidx.core.content.ContextCompat
import kotlinx.coroutines.delay
import java.text.Normalizer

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
    var now by mutableStateOf<NowPlaying?>(null)
    /** Tem som saindo do celular agora (de qualquer app)? */
    var active by mutableStateOf(false)
    var volume by mutableIntStateOf(0)
    var maxVolume by mutableIntStateOf(15)
}

object MediaHub {
    // Botões de mídia: funcionam com qualquer player, sem permissão.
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
        var artId = ""
        var artVersion = -1
        var art: ImageBitmap? = null
        var palette: List<androidx.compose.ui.graphics.Color>? = null
        var silent = 9 // até confirmar que tem som, considera parado
        while (true) {
            st.volume = am.getStreamVolume(AudioManager.STREAM_MUSIC)
            st.maxVolume = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
            st.active = am.isMusicActive
            silent = if (st.active) 0 else silent + 1
            val p = Music.now.value
            if (p != null && p.id != artId) { artId = p.id; art = null; palette = null; artVersion = -1 }
            // a capa chega um pouco depois do nome (vem da internet)
            if (p != null && art == null && artVersion != Music.version.intValue) {
                artVersion = Music.version.intValue
                val bmp = withContext(Dispatchers.IO) { Music.coverBitmap(ctx, p.id) }
                if (bmp != null) {
                    palette = withContext(Dispatchers.Default) { runCatching { coverPalette(bmp) }.getOrNull() }
                    art = bmp.asImageBitmap()
                }
            }
            // o player pode ter sido fechado sem avisar: sem som há alguns segundos = parado
            st.now = p?.let { NowPlaying(it.title, it.artist, art, it.durationMs, it.positionNow(), it.playing && silent < 4, palette) }
            delay(if (st.now?.playing == true) 1000 else 2000)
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
