package com.galvas.hub.system

import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.media.AudioManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.galvas.hub.R
import com.galvas.hub.data.Store
import org.json.JSONObject

// ===================== Volume por app =====================

/**
 * Volume por app, em duas camadas:
 * 1) Ao trocar de app, o volume de mídia muda para o valor salvo daquele app (e aprende quando você ajusta).
 * 2) Players que liberam o áudio para equalizadores (Spotify, YouTube Music, Deezer, Samsung Music…)
 *    ganham som independente: mesmo tocando no fundo, ficam no volume deles, não no do app da tela.
 */
object AppVolume {
    fun load(s: Store): MutableMap<String, Int> {
        val o = JSONObject(s.getString("appVol", "{}"))
        return o.keys().asSequence().associateWith { o.getInt(it) }.toMutableMap()
    }

    fun save(s: Store, map: Map<String, Int>) {
        val o = JSONObject()
        map.forEach { (k, v) -> o.put(k, v) }
        s.putString("appVol", o.toString())
    }

    /** Curva aproximada do volume do Android (porcentagem -> decibéis). */
    fun pctToDb(pct: Int): Float = if (pct <= 0) -60f else -45f * (1f - pct / 100f)

    /** Apps que tocam com som independente (deixam ajustar o áudio, como o Spotify). */
    fun independent(s: Store): Set<String> {
        val a = org.json.JSONArray(s.getString("avIndep", "[]"))
        return (0 until a.length()).map { a.getString(it) }.toSet()
    }

    fun markIndependent(s: Store, pkg: String) {
        val set = independent(s)
        if (pkg !in set) s.putString("avIndep", org.json.JSONArray((set + pkg).toList()).toString())
    }
}

// ===================== Respostas do assistente por notificação =====================

object ReplyMode {
    const val SPEAK = 0      // sempre falar
    const val NOTIFY = 1     // sempre notificar
    const val AUTO = 2       // fala; se o celular estiver no silencioso/vibrar, notifica

    fun get(s: Store) = s.getLong("replyMode", AUTO.toLong()).toInt()
    fun set(s: Store, mode: Int) = s.putLong("replyMode", mode.toLong())

    fun shouldNotify(ctx: Context, mode: Int): Boolean = when (mode) {
        NOTIFY -> true
        SPEAK -> false
        else -> ctx.getSystemService(AudioManager::class.java)?.ringerMode != AudioManager.RINGER_MODE_NORMAL
    }
}

object AssistantNotify {
    private const val CHANNEL = "assistente"
    private var nextId = 500

    @SuppressLint("MissingPermission")
    fun reply(ctx: Context, question: String, answer: String) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm?.createNotificationChannel(
            NotificationChannel(CHANNEL, "Respostas do assistente", NotificationManager.IMPORTANCE_HIGH),
        )
        val n = NotificationCompat.Builder(ctx, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_hub)
            .setContentTitle("Galvas Hub")
            .setContentText(answer)
            .setStyle(NotificationCompat.BigTextStyle().bigText(answer).setSummaryText("Você: $question"))
            .setColor(0xFF7B5CFF.toInt())
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(Launch.tabPi(ctx, 4))
            .setAutoCancel(true)
            .build()
        try {
            if (NotificationManagerCompat.from(ctx).areNotificationsEnabled()) {
                NotificationManagerCompat.from(ctx).notify(nextId++, n)
            }
        } catch (_: SecurityException) {
        }
    }
}
