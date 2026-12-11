package com.galvas.hub.system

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
class MediaListener : NotificationListenerService()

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
)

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
    LaunchedEffect(Unit) {
        val am = ctx.getSystemService(AudioManager::class.java)!!
        var lastKey = ""
        var art: ImageBitmap? = null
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
                if (key != lastKey) {
                    lastKey = key
                    art = (m.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
                        ?: m.getBitmap(MediaMetadata.METADATA_KEY_ART))?.asImageBitmap()
                }
                val playing = ps?.state == PlaybackState.STATE_PLAYING
                var pos = ps?.position ?: 0L
                if (playing && ps != null) {
                    pos += ((SystemClock.elapsedRealtime() - ps.lastPositionUpdateTime) * ps.playbackSpeed).toLong()
                }
                val dur = m.getLong(MediaMetadata.METADATA_KEY_DURATION)
                if (dur > 0) pos = pos.coerceAtMost(dur)
                st.now = NowPlaying(title, artist, art, dur, pos.coerceAtLeast(0), playing)
            } else {
                st.now = null
            }
            delay(500)
        }
    }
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
