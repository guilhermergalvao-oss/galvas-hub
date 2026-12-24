package com.galvas.hub.system

import android.annotation.SuppressLint
import android.app.AppOpsManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.media.AudioManager
import android.media.ImageReader
import android.media.audiofx.AudioEffect
import android.media.audiofx.DynamicsProcessing
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.Process
import android.provider.Settings
import android.speech.tts.TextToSpeech
import android.util.DisplayMetrics
import android.view.WindowManager
import android.widget.Toast
import androidx.compose.runtime.mutableStateOf
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import com.galvas.hub.R
import com.galvas.hub.data.Store
import kotlinx.coroutines.*
import java.util.Locale

/**
 * Extras da versão 16 (barra lateral, volume por app, pausa do jogo, resumo ao desbloquear), refeitos sem
 * Acessibilidade e sem leitura de notificações. Usam "aparecer sobre outros apps" e "acesso ao uso".
 */
object Turbo {
    val running = mutableStateOf(false)

    fun on(s: Store) = s.getBool("turboOn", false)
    fun canOverlay(ctx: Context) = Settings.canDrawOverlays(ctx)

    @Suppress("DEPRECATION")
    fun hasUsage(ctx: Context): Boolean {
        val ops = ctx.getSystemService(AppOpsManager::class.java) ?: return false
        val m = if (Build.VERSION.SDK_INT >= 29) ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), ctx.packageName)
        else ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), ctx.packageName)
        return m == AppOpsManager.MODE_ALLOWED
    }

    /** Ligado e com pelo menos uma das permissões. */
    fun active(ctx: Context) = on(Store(ctx)) && (canOverlay(ctx) || hasUsage(ctx))

    fun set(ctx: Context, on: Boolean) { Store(ctx).putBool("turboOn", on); sync(ctx) }

    /** Liga ou desliga o serviço conforme o que você escolheu. */
    fun sync(ctx: Context) {
        val i = Intent(ctx, HubService::class.java)
        runCatching { if (active(ctx)) ContextCompat.startForegroundService(ctx, i) else if (running.value) ctx.stopService(i) }
    }

    fun openOverlaySettings(ctx: Context) = open(ctx, Settings.ACTION_MANAGE_OVERLAY_PERMISSION)
    fun openUsageSettings(ctx: Context) = open(ctx, Settings.ACTION_USAGE_ACCESS_SETTINGS)
    private fun open(ctx: Context, action: String) {
        val i = Intent(action, Uri.parse("package:${ctx.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { ctx.startActivity(i) }.onFailure { runCatching { ctx.startActivity(Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }
    }

    // ---------------- apps onde a barra some ----------------
    private val BANKS = listOf("banco", "banking", "bank", "nubank", "nu.production", "itau", "bradesco", "santander", "gabba.caixa", "caixa.", "br.com.bb.",
        "intermedium", "picpay", "mercadopago", "sicredi", "sicoob", "sicoobnet", "pagseguro", "pagbank", "neon", "banrisul", "c6bank", "btgpactual", "will.app")

    /** Parece app de banco? (pelo nome do pacote ou pelo nome do app) */
    fun isBank(pkg: String, label: String): Boolean {
        val l = norm(label)
        return BANKS.any { pkg.lowercase().contains(it) } || l == "inter" || l == "caixa" || l == "next" ||
            Regex("\\b(banco|bank|nubank|itau|bradesco|santander|picpay|sicredi|sicoob|mercado pago)\\b").containsMatchIn(l)
    }

    fun hiddenApps(s: Store): Set<String> {
        val a = org.json.JSONArray(s.getString("edgeHide", "[]"))
        return (0 until a.length()).map { a.getString(it) }.toSet()
    }
    fun setHiddenApps(s: Store, set: Set<String>) = s.putString("edgeHide", org.json.JSONArray(set.toList()).toString())
}

class HubService : Service(), TextToSpeech.OnInitListener {
    companion object {
        @SuppressLint("StaticFieldLeak") private var instance: HubService? = null
        private const val PAUSE = "com.galvas.hub.EXTRAS_PAUSE"
        private const val SHOT = "com.galvas.hub.EXTRAS_SHOT"
        private const val ID = 82

        /** Esconde a barra enquanto a tela é capturada. */
        fun hideForShot(hide: Boolean) { instance?.let { it.shooting = hide; it.syncEdge() } }

        fun shot(ctx: Context, code: Int, data: Intent, analyze: Boolean, question: String?) = ContextCompat.startForegroundService(
            ctx, Intent(ctx, HubService::class.java).setAction(SHOT).putExtra("code", code).putExtra("data", data)
                .putExtra("analyze", analyze).putExtra("question", question),
        )
    }

    private val main = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private lateinit var store: Store
    private lateinit var am: AudioManager
    private var edge: EdgeBar? = null
    private var answer: AnswerOverlay? = null
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var watch: Job? = null
    private var shooting = false
    private var overBank = false
    private var current: String? = null
    private val banks = HashMap<String, Boolean>()
    private val isApp = HashMap<String, Boolean>()

    override fun onBind(i: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        store = Store(this)
        am = getSystemService(AudioManager::class.java)!!
        instance = this
        Music.start(this)
        listen(fxReceiver, AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION, AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION)
        listen(volReceiver, "android.media.VOLUME_CHANGED_ACTION")
        listen(screenReceiver, Intent.ACTION_SCREEN_ON, Intent.ACTION_SCREEN_OFF, Intent.ACTION_USER_PRESENT)
        prefs.registerOnSharedPreferenceChangeListener(prefListener)
        Turbo.running.value = true
    }

    private fun listen(r: BroadcastReceiver, vararg actions: String) =
        ContextCompat.registerReceiver(this, r, IntentFilter().apply { actions.forEach { addAction(it) } }, ContextCompat.RECEIVER_EXPORTED)

    override fun onStartCommand(i: Intent?, flags: Int, startId: Int): Int {
        when (i?.action) {
            PAUSE -> { foreground(false); Turbo.set(this, false); stopSelf(); return START_NOT_STICKY }
            SHOT -> {
                foreground(true)
                val data = IntentCompat.getParcelableExtra(i, "data", Intent::class.java)
                if (data == null) { endShot(); return START_NOT_STICKY }
                // espera o aviso do Android sumir da tela
                main.postDelayed({ capture(i.getIntExtra("code", 0), data, i.getBooleanExtra("analyze", false), i.getStringExtra("question")) }, 700)
            }
            else -> foreground(false)
        }
        if (!Turbo.active(this)) return START_NOT_STICKY.also { if (i?.action != SHOT) stopSelf() }
        syncEdge()
        startWatch()
        return START_STICKY
    }

    private fun foreground(shot: Boolean) {
        getSystemService(NotificationManager::class.java)
            ?.createNotificationChannel(NotificationChannel("extras", "Barra e extras", NotificationManager.IMPORTANCE_MIN))
        val pause = PendingIntent.getService(this, 82, Intent(this, HubService::class.java).setAction(PAUSE), PendingIntent.FLAG_IMMUTABLE)
        val n: Notification = NotificationCompat.Builder(this, "extras")
            .setSmallIcon(R.drawable.ic_stat_hub).setContentTitle(if (shot) "Lendo a tela" else "Extras do Hub ligados")
            .setContentIntent(Launch.tabPi(this, com.galvas.hub.Tabs.EXTRAS)).setOngoing(true)
            .addAction(0, "Desligar os extras", pause).build()
        when {
            Build.VERSION.SDK_INT >= 34 -> startForeground(ID, n,
                if (shot) ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION else ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
            Build.VERSION.SDK_INT >= 29 && shot -> startForeground(ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
            Build.VERSION.SDK_INT >= 29 -> startForeground(ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_NONE)
            else -> startForeground(ID, n)
        }
    }

    override fun onDestroy() {
        instance = null
        Turbo.running.value = false
        listOf(fxReceiver, volReceiver, screenReceiver).forEach { runCatching { unregisterReceiver(it) } }
        runCatching { prefs.unregisterOnSharedPreferenceChangeListener(prefListener) }
        sessions.values.forEach { runCatching { it.fx.release() } }
        sessions.clear()
        GameBreak.stop()
        edge?.hide(); answer?.hide()
        runCatching { tts?.shutdown() }
        scope.cancel()
        super.onDestroy()
    }

    // ---------------- barra lateral ----------------
    private val prefs by lazy { getSharedPreferences("hub", Context.MODE_PRIVATE) }
    private val prefListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        when (key) {
            "appVol", "avOn" -> applyGains()
            "edgeOn", "edgeHide" -> { overBank = current?.let { hideOver(it) } ?: false; syncEdge() }
        }
    }

    private fun syncEdge() {
        val show = Turbo.on(store) && store.getBool("edgeOn", true) && Turbo.canOverlay(this) && !shooting && !overBank
        if (show) (edge ?: EdgeBar(this).also { edge = it }).show() else edge?.hide()
    }

    private fun hideOver(pkg: String) = pkg in Turbo.hiddenApps(store) || banks.getOrPut(pkg) {
        val label = runCatching { packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString() }.getOrDefault("")
        Turbo.isBank(pkg, label)
    }

    // ---------------- qual app está na frente ----------------
    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            when (i.action) {
                Intent.ACTION_SCREEN_OFF -> { watch?.cancel(); watch = null; current?.let { GameBreak.onApp(this@HubService, "") } }
                Intent.ACTION_SCREEN_ON -> startWatch()
                Intent.ACTION_USER_PRESENT -> { current = null; if (Turbo.canOverlay(c)) Briefing.onUnlock(applicationContext) }
            }
        }
    }

    /** Olha a cada segundo qual app abriu. Com a tela apagada, para (não gasta bateria à toa). */
    private fun startWatch() {
        if (watch?.isActive == true || getSystemService(PowerManager::class.java)?.isInteractive == false) return
        val us = getSystemService(UsageStatsManager::class.java) ?: return
        watch = scope.launch {
            var from = System.currentTimeMillis() - 60_000
            while (isActive) {
                val now = System.currentTimeMillis()
                val top = withContext(Dispatchers.Default) { runCatching { topApp(us, from, now) }.getOrNull() }
                from = now - 1500 // o Android às vezes registra com um pouco de atraso
                if (top != null && top != current) onApp(top)
                delay(1000)
            }
        }
    }

    private fun topApp(us: UsageStatsManager, from: Long, to: Long): String? {
        val ev = us.queryEvents(from, to) ?: return null
        val e = UsageEvents.Event()
        var top: String? = null
        @Suppress("DEPRECATION")
        while (ev.hasNextEvent()) { ev.getNextEvent(e); if (e.eventType == UsageEvents.Event.MOVE_TO_FOREGROUND) top = e.packageName }
        return top
    }

    private fun onApp(pkg: String) {
        val prev = current
        current = pkg
        val bank = hideOver(pkg)
        if (bank != overBank) { overBank = bank; if (bank) answer?.hide(); syncEdge() }
        GameBreak.onApp(this, pkg)

        // volume por app: só apps "de verdade" (não a tela inicial, o teclado…)
        if (!isApp.getOrPut(pkg) { packageManager.getLaunchIntentForPackage(pkg) != null } || !store.getBool("avOn", true)) return
        val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val map = AppVolume.load(store)
        // aprende: guarda o volume que estava no app que você acabou de sair
        if (prev != null && prev in map) {
            map[prev] = Math.round(am.getStreamVolume(AudioManager.STREAM_MUSIC) * 100f / max)
            AppVolume.save(store, map)
        }
        map[pkg]?.let { pct -> runCatching { am.setStreamVolume(AudioManager.STREAM_MUSIC, Math.round(pct * max / 100f), 0) } }
        applyGains()
    }

    // ---------------- som independente (players que liberam o áudio para equalizadores) ----------------
    private class SessionFx(val pkg: String, val fx: DynamicsProcessing)
    private val sessions = HashMap<Int, SessionFx>()

    private val fxReceiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            val sid = i.getIntExtra(AudioEffect.EXTRA_AUDIO_SESSION, 0)
            if (sid <= 0) return
            if (i.action == AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION) attach(sid, i.getStringExtra(AudioEffect.EXTRA_PACKAGE_NAME) ?: return)
            else sessions.remove(sid)?.let { s -> runCatching { s.fx.release() } }
        }
    }

    // quando você aperta o volume, recalcula o som dos players no fundo
    private val volReceiver = object : BroadcastReceiver() { override fun onReceive(c: Context, i: Intent) = applyGains() }

    private fun attach(sid: Int, pkg: String) {
        if (Build.VERSION.SDK_INT < 28 || sessions.containsKey(sid)) return
        runCatching {
            val cfg = DynamicsProcessing.Config.Builder(
                DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION, 2, false, 0, false, 0, false, 0, true,
            ).build()
            val fx = DynamicsProcessing(0, sid, cfg)
            // limitador para não estourar quando o volume do app passa do geral
            fx.setLimiterAllChannelsTo(DynamicsProcessing.Limiter(true, true, 0, 1f, 60f, 10f, -1f, 0f))
            fx.enabled = true
            sessions[sid] = SessionFx(pkg, fx)
            AppVolume.markIndependent(store, pkg)
            applyGains()
        } // aparelho não deixou: esse app fica só com a troca de volume normal
    }

    /** Ajusta o som de cada player relativo ao volume geral do celular. */
    private fun applyGains() {
        if (Build.VERSION.SDK_INT < 28 || sessions.isEmpty()) return
        val on = store.getBool("avOn", true)
        val map = AppVolume.load(store)
        val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val master = am.getStreamVolume(AudioManager.STREAM_MUSIC) * 100 / max
        sessions.values.forEach { s ->
            val target = map[s.pkg]
            val gain = if (!on || target == null || master == 0) 0f
            else (AppVolume.pctToDb(target) - AppVolume.pctToDb(master)).coerceIn(-60f, 12f)
            runCatching { s.fx.setInputGainAllChannelsTo(gain) }
        }
    }

    // ---------------- print e análise da tela ----------------
    @Suppress("DEPRECATION")
    private fun capture(code: Int, data: Intent, analyze: Boolean, question: String?) {
        var done = false
        var projection: MediaProjection? = null
        var reader: ImageReader? = null
        fun finish(b: Bitmap?) {
            if (done) return
            done = true
            runCatching { projection?.stop() }; runCatching { reader?.close() }
            shooting = false
            if (Turbo.active(this)) { foreground(false); syncEdge() }
            if (b == null) { toast("Não consegui ver a tela."); endShot(); return }
            ScreenTools.keepLast(this, b)
            if (analyze) explain(b, question)
            else scope.launch {
                val ok = withContext(Dispatchers.IO) { ScreenTools.save(this@HubService, b) } != null
                toast(if (ok) "Print salvo em Imagens/Galvas Hub" else "Não consegui salvar o print.")
                endShot()
            }
        }
        try {
            val p = getSystemService(MediaProjectionManager::class.java).getMediaProjection(code, data)!!
            projection = p
            p.registerCallback(object : MediaProjection.Callback() { override fun onStop() = finish(null) }, main)
            val dm = DisplayMetrics().also { getSystemService(WindowManager::class.java).defaultDisplay.getRealMetrics(it) }
            val r = ImageReader.newInstance(dm.widthPixels, dm.heightPixels, PixelFormat.RGBA_8888, 2)
            reader = r
            p.createVirtualDisplay("print", dm.widthPixels, dm.heightPixels, dm.densityDpi, DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, r.surface, null, main)
            r.setOnImageAvailableListener({
                if (done) return@setOnImageAvailableListener
                val img = runCatching { r.acquireLatestImage() }.getOrNull() ?: return@setOnImageAvailableListener
                val bmp = runCatching {
                    val pl = img.planes[0]
                    val wide = Bitmap.createBitmap(pl.rowStride / pl.pixelStride, img.height, Bitmap.Config.ARGB_8888)
                    wide.copyPixelsFromBuffer(pl.buffer)
                    Bitmap.createBitmap(wide, 0, 0, img.width, img.height)
                }.getOrNull()
                runCatching { img.close() }
                finish(bmp)
            }, main)
            main.postDelayed({ finish(null) }, 4000)
        } catch (e: Exception) { finish(null) }
    }

    private fun explain(b: Bitmap, question: String?) {
        val ov = if (Turbo.canOverlay(this)) AnswerOverlay(this).also { answer?.hide(); answer = it } else null
        ov?.onSave = { scope.launch(Dispatchers.IO) { ScreenTools.save(this@HubService, b) } }
        ov?.onAskMore = { startActivity(Launch.tab(this, com.galvas.hub.Tabs.VOICE)) }
        ov?.onClosed = { tts?.stop(); endShot() }
        ov?.showLoading(b) ?: toast("Analisando a tela…")
        if (tts == null) tts = TextToSpeech(applicationContext, this)
        scope.launch {
            val q = question?.takeIf { it.isNotBlank() }
                ?: "Explique o que aparece nesta tela. Se tiver algum erro ou aviso, diga o que significa e como resolver."
            val r = com.galvas.hub.voice.Ai.askImage(store, q, withContext(Dispatchers.Default) { ScreenTools.toBase64(b) })
            ov?.showText(r)
            if (ov == null || ReplyMode.shouldNotify(this@HubService, ReplyMode.get(store))) AssistantNotify.reply(this@HubService, "Análise da tela", r)
            else if (ttsReady) tts?.speak(r, TextToSpeech.QUEUE_FLUSH, null, "shot")
            if (ov == null) endShot()
        }
    }

    /** Se o serviço só ligou para o print, desliga. */
    private fun endShot() {
        shooting = false
        if (Turbo.active(this)) syncEdge() else stopSelf()
    }

    override fun onInit(status: Int) {
        ttsReady = status == TextToSpeech.SUCCESS
        if (ttsReady) tts?.language = Locale("pt", "BR")
    }

    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
}
