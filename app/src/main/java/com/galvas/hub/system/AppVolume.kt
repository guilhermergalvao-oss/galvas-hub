package com.galvas.hub.system

import android.accessibilityservice.AccessibilityService
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.media.AudioManager
import android.media.audiofx.AudioEffect
import android.media.audiofx.DynamicsProcessing
import androidx.core.content.ContextCompat
import kotlinx.coroutines.launch
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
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
    @Volatile var lastApp: String? = null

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

    fun isServiceOn(ctx: Context): Boolean {
        val enabled = Settings.Secure.getString(ctx.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: return false
        return enabled.split(':').any { it.startsWith(ctx.packageName + "/") && it.endsWith("AppVolumeService") }
    }

    fun openSettings(ctx: Context) {
        ctx.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}

class AppVolumeService : AccessibilityService(), android.speech.tts.TextToSpeech.OnInitListener {
    companion object {
        /** Serviço em execução (para o app pedir prints e análises). */
        @Volatile var instance: AppVolumeService? = null
    }

    private val handler = android.os.Handler(android.os.Looper.getMainLooper())
    private val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Main)
    private var tts: android.speech.tts.TextToSpeech? = null
    private var answer: AnswerOverlay? = null
    private var lastShot: android.graphics.Bitmap? = null

    override fun onInit(status: Int) {
        if (status == android.speech.tts.TextToSpeech.SUCCESS) tts?.language = java.util.Locale("pt", "BR")
    }

    private fun toast(msg: String) = android.widget.Toast.makeText(this, msg, android.widget.Toast.LENGTH_SHORT).show()

    @SuppressLint("NewApi")
    /** Tira o print da tela (esconde a barra e o card antes, para não aparecerem no print). */
    private fun captureScreen(cb: (android.graphics.Bitmap?) -> Unit) {
        if (android.os.Build.VERSION.SDK_INT < 30) { toast("Prints precisam do Android 11 ou mais novo."); cb(null); return }
        val hadEdge = edge?.isShowing == true
        edge?.hide()
        answer?.hide()
        handler.postDelayed({
            takeScreenshot(
                android.view.Display.DEFAULT_DISPLAY, mainExecutor,
                object : TakeScreenshotCallback {
                    override fun onSuccess(r: ScreenshotResult) {
                        val hw = android.graphics.Bitmap.wrapHardwareBuffer(r.hardwareBuffer, r.colorSpace)
                        val bmp = hw?.copy(android.graphics.Bitmap.Config.ARGB_8888, false)
                        r.hardwareBuffer.close()
                        if (hadEdge) edge?.show()
                        cb(bmp)
                    }
                    override fun onFailure(errorCode: Int) {
                        if (hadEdge) edge?.show()
                        cb(null)
                    }
                },
            )
        }, 350)
    }

    fun doPrint(delayMs: Long) {
        handler.postDelayed({
            captureScreen { b ->
                if (b == null) { toast("Não consegui tirar o print."); return@captureScreen }
                ScreenTools.keepLast(this, b)
                toast(if (ScreenTools.save(this, b) != null) "Print salvo em Imagens/Galvas Hub" else "Não consegui salvar o print.")
            }
        }, delayMs)
    }

    fun doAnalyze(question: String?, delayMs: Long) {
        handler.postDelayed({
            captureScreen { b ->
                if (b == null) { toast("Não consegui tirar o print."); return@captureScreen }
                lastShot = b
                ScreenTools.keepLast(this, b)
                val ov = answer ?: AnswerOverlay(this).also { answer = it }
                ov.onSave = { lastShot?.let { ScreenTools.save(this, it) } }
                ov.onAskMore = { startActivity(Launch.tab(this, 4)) }
                ov.showLoading(b)
                val q = question?.takeIf { it.isNotBlank() }
                    ?: "Explique o que aparece nesta tela. Se tiver algum erro ou aviso, diga o que significa e como resolver."
                scope.launch {
                    val r = com.galvas.hub.voice.Ai.askImage(store, q, ScreenTools.toBase64(b))
                    ov.showText(r)
                    if (ReplyMode.shouldNotify(this@AppVolumeService, ReplyMode.get(store))) {
                        AssistantNotify.reply(this@AppVolumeService, "Análise da tela", r)
                    } else {
                        if (tts == null) tts = android.speech.tts.TextToSpeech(applicationContext, this@AppVolumeService)
                        handler.postDelayed({ tts?.speak(r, android.speech.tts.TextToSpeech.QUEUE_FLUSH, null, "shot") }, 400)
                    }
                }
            }
        }, delayMs)
    }

    private var current: String? = null
    private val isApp = HashMap<String, Boolean>()
    private lateinit var store: Store
    private lateinit var am: AudioManager
    private var edge: EdgeBar? = null

    // ---- Som independente: players que liberam o áudio para equalizadores ----
    private class SessionFx(val pkg: String, val fx: DynamicsProcessing)
    private val sessions = HashMap<Int, SessionFx>()

    private val fxReceiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            val sid = i.getIntExtra(AudioEffect.EXTRA_AUDIO_SESSION, 0)
            if (sid <= 0) return
            when (i.action) {
                AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION -> {
                    val pkg = i.getStringExtra(AudioEffect.EXTRA_PACKAGE_NAME) ?: return
                    attach(sid, pkg)
                }
                AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION ->
                    sessions.remove(sid)?.fx?.let { runCatching { it.release() } }
            }
        }
    }

    // Quando você aperta o volume, recalcula o som dos players no fundo
    private val volReceiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) = applyGains()
    }

    private val prefs by lazy { getSharedPreferences("hub", Context.MODE_PRIVATE) }
    private val prefListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        when (key) {
            "appVol", "avOn" -> applyGains()
            "edgeOn" -> syncEdge()
        }
    }

    private val unlockReceiver = object : android.content.BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) { Briefing.onUnlock(applicationContext) }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        store = Store(this)
        am = getSystemService(AudioManager::class.java)!!
        ContextCompat.registerReceiver(
            this, fxReceiver,
            IntentFilter().apply {
                addAction(AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION)
                addAction(AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION)
            },
            ContextCompat.RECEIVER_EXPORTED,
        )
        ContextCompat.registerReceiver(
            this, volReceiver, IntentFilter("android.media.VOLUME_CHANGED_ACTION"), ContextCompat.RECEIVER_EXPORTED,
        )
        prefs.registerOnSharedPreferenceChangeListener(prefListener)
        // desbloqueou o celular: resumo da manhã (uma vez por dia)
        ContextCompat.registerReceiver(this, unlockReceiver, IntentFilter(Intent.ACTION_USER_PRESENT), ContextCompat.RECEIVER_EXPORTED)
        syncEdge()
        instance = this
        tts = android.speech.tts.TextToSpeech(applicationContext, this)
    }

    override fun onDestroy() {
        runCatching { unregisterReceiver(fxReceiver) }
        runCatching { unregisterReceiver(volReceiver) }
        runCatching { unregisterReceiver(unlockReceiver) }
        runCatching { prefs.unregisterOnSharedPreferenceChangeListener(prefListener) }
        sessions.values.forEach { runCatching { it.fx.release() } }
        sessions.clear()
        edge?.hide()
        answer?.hide()
        runCatching { tts?.shutdown() }
        scope.coroutineContext[kotlinx.coroutines.Job]?.cancel()
        if (instance === this) instance = null
        super.onDestroy()
    }

    private fun syncEdge() {
        val on = store.getBool("edgeOn", true)
        if (on) { if (edge == null) edge = EdgeBar(this); edge?.show() } else edge?.hide()
    }

    private fun attach(sid: Int, pkg: String) {
        if (sessions.containsKey(sid)) return
        try {
            val cfg = DynamicsProcessing.Config.Builder(
                DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION, 2,
                false, 0, false, 0, false, 0, true,
            ).build()
            val fx = DynamicsProcessing(0, sid, cfg)
            // limitador para não estourar quando o volume do app passa do geral
            fx.setLimiterAllChannelsTo(DynamicsProcessing.Limiter(true, true, 0, 1f, 60f, 10f, -1f, 0f))
            fx.enabled = true
            sessions[sid] = SessionFx(pkg, fx)
            AppVolume.markIndependent(store, pkg)
            applyGains()
        } catch (e: Exception) {
            // aparelho não deixou: esse app fica só com a troca de volume normal
        }
    }

    /** Ajusta o som de cada player relativo ao volume geral do celular. */
    private fun applyGains() {
        if (!::store.isInitialized || sessions.isEmpty()) return
        val on = store.getBool("avOn", true)
        val map = AppVolume.load(store)
        val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val masterPct = am.getStreamVolume(AudioManager.STREAM_MUSIC) * 100 / max
        sessions.values.forEach { s ->
            val target = map[s.pkg]
            val gain = if (!on || target == null || masterPct == 0) 0f
            else (AppVolume.pctToDb(target) - AppVolume.pctToDb(masterPct)).coerceIn(-60f, 12f)
            runCatching { s.fx.setInputGainAllChannelsTo(gain) }
        }
    }

    // ---- Troca de volume ao mudar de app ----
    override fun onAccessibilityEvent(e: AccessibilityEvent?) {
        if (e == null || e.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        if (!::store.isInitialized) return
        val pkg = e.packageName?.toString() ?: return
        if (pkg == current) return
        // Ignora teclado, barra de notificações, tela inicial etc.: só apps "de verdade"
        val real = isApp.getOrPut(pkg) { packageManager.getLaunchIntentForPackage(pkg) != null }
        if (!real) return

        val prev = current
        current = pkg
        AppVolume.lastApp = pkg
        GameBreak.onApp(this, pkg)
        if (!store.getBool("avOn", true)) return

        val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val map = AppVolume.load(store)

        // Aprende: guarda o volume que estava no app que você acabou de sair
        if (prev != null && prev in map) {
            map[prev] = Math.round(am.getStreamVolume(AudioManager.STREAM_MUSIC) * 100f / max)
            AppVolume.save(store, map)
        }
        // Aplica o volume do app que abriu
        map[pkg]?.let { pct -> am.setStreamVolume(AudioManager.STREAM_MUSIC, Math.round(pct * max / 100f), 0) }
        applyGains()
    }

    override fun onInterrupt() {}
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
