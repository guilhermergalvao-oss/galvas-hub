package com.galvas.hub.system

import android.accessibilityservice.AccessibilityService
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.view.GestureDetector
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import org.json.JSONObject
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.random.Random

/**
 * Um bicho animado (pacote Duelyst): uma folha PNG + os recortes de cada quadro.
 * Animações: idle, breathing, run, attack, hit, death. Os desenhos olham para a direita.
 */
class PetKind(val id: String, val size: Int, val anims: Map<String, List<IntArray>>) {
    val name: String = id.substringAfter('_').replace(Regex("(mk2|02|tier2)$"), "")
        .replaceFirstChar { it.uppercase() }
    fun has(a: String) = anims[a]?.isNotEmpty() == true
}

object PetCatalog {
    @Volatile private var cache: JSONObject? = null
    private fun index(ctx: Context): JSONObject? = cache ?: runCatching {
        JSONObject(ctx.assets.open("pets/duelyst.json").bufferedReader().readText())
    }.getOrNull()?.also { cache = it }

    fun ids(ctx: Context): List<String> = index(ctx)?.keys()?.asSequence()?.toList() ?: emptyList()

    fun kind(ctx: Context, id: String): PetKind? = runCatching {
        val o = index(ctx)!!.getJSONObject(id)
        val a = o.getJSONObject("a")
        val m = a.keys().asSequence().associateWith { k ->
            val arr = a.getJSONArray(k)
            (0 until arr.length()).map { i -> val f = arr.getJSONArray(i); IntArray(6) { f.getInt(it) } }
        }
        PetKind(id, o.getJSONArray("s").getInt(0), m)
    }.getOrNull()

    fun sheet(ctx: Context, k: PetKind): Bitmap? = runCatching {
        ctx.assets.open("pets/duelyst/${k.id}.png").use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inScaled = false }) }
    }.getOrNull()
}

/**
 * Bichinhos virtuais por cima de qualquer tela (usa o serviço de acessibilidade do Galvas Hub).
 * Andam sozinhos, dormem, reagem ao toque, dá para pegar e arrastar. Segure para mandar embora.
 */
object Pets {
    private val live = mutableListOf<PetWindow>()
    const val MAX = 3

    fun count() = live.size

    /** Chama um bicho aleatório (até 3 de uma vez). Devolve o nome, ou um aviso. */
    fun spawn(ctx: Context): String {
        val s = AppVolumeService.instance ?: return "Ligue o serviço de Acessibilidade do Galvas Hub para os bichinhos aparecerem."
        val all = PetCatalog.ids(ctx)
        if (all.isEmpty()) return "Ainda não tem bichos instalados no app."
        if (live.size >= MAX) { live.removeAt(0).remove() }
        val used = live.map { it.kind.id }.toSet()
        val k = PetCatalog.kind(ctx, all.filter { it !in used }.ifEmpty { all }.random()) ?: return "Não consegui abrir esse bicho."
        val sheet = PetCatalog.sheet(ctx, k) ?: return "Não consegui abrir o desenho do ${k.name}."
        live += PetWindow(s, k, sheet) { live.remove(it) }.also { it.show() }
        return "${k.name} apareceu!"
    }

    fun clear() { live.toList().forEach { it.remove() }; live.clear() }

    /** Todos os bichos na tela comemoram (ex.: você terminou um desafio). */
    fun celebrate(msg: String = "Boa!!") { live.forEach { it.celebrate(msg) } }
}

@SuppressLint("ClickableViewAccessibility", "ViewConstructor")
private class PetWindow(
    private val s: AccessibilityService, val kind: PetKind, private val sheet: Bitmap, private val onGone: (PetWindow) -> Unit,
) {
    private val wm = s.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val dm = s.resources.displayMetrics
    private val d = dm.density
    private val sizePx = (140 * d).toInt()   // o desenho ocupa a metade de baixo do quadro
    private val win = sizePx                     // o balão de fala cabe na parte vazia de cima

    private val lp = WindowManager.LayoutParams(
        win, win, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
        PixelFormat.TRANSLUCENT,
    ).apply {
        gravity = Gravity.TOP or Gravity.START
        x = Random.nextInt(0, (dm.widthPixels - win).coerceAtLeast(1))
        y = (dm.heightPixels * Random.nextDouble(0.45, 0.75)).toInt()
    }

    // estado
    private var anim = "idle"; private var faceLeft = Random.nextBoolean(); private var frame = 0
    private var tx = lp.x.toFloat(); private var ty = lp.y.toFloat()
    private var px = lp.x.toFloat(); private var py = lp.y.toFloat()
    private var mode = Mode.IDLE; private var modeUntil = 0L
    private var bubble: String? = null; private var bubbleUntil = 0L
    private var hearts = 0f; private var hop = 0f
    private var grabbed = false
    private var shown = false
    private enum class Mode { IDLE, WALK, SLEEP, SPECIAL, CARRIED, LEAVING }
    private var nextCheck = 0L

    private val view = object : View(s) {
        val pix = Paint().apply { isFilterBitmap = false; isAntiAlias = false }   // pixel art nítida
        val shadow = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x55000000 }
        val bub = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
        val txt = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK; textSize = 12 * d; typeface = Typeface.DEFAULT_BOLD; textAlign = Paint.Align.CENTER }
        val heart = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFF4D7A.toInt(); textSize = 18 * d; textAlign = Paint.Align.CENTER }
        override fun onDraw(c: Canvas) {
            val cx = width / 2f; val base = height * 0.92f
            // sombra no chão (some quando está no ar)
            val air = if (mode == Mode.CARRIED) 18 * d else hop
            val sw = sizePx * 0.45f * (1f - (air / (60 * d)).coerceIn(0f, 0.6f))
            c.drawOval(RectF(cx - sw / 2, base - 5 * d, cx + sw / 2, base + 3 * d), shadow)
            // quadro atual
            val list = kind.anims[anim] ?: kind.anims["idle"] ?: kind.anims["breathing"] ?: kind.anims.values.first()
            val f = list[(if (mode == Mode.SLEEP) 0 else frame).mod(list.size)]
            val k = sizePx.toFloat() / kind.size          // escala do quadro original
            val left = cx - sizePx / 2f; val top = base - sizePx * 0.86f - air  // os pés ficam ~14% acima do fim do quadro
            val dst = RectF(left + f[4] * k, top + f[5] * k, left + (f[4] + f[2]) * k, top + (f[5] + f[3]) * k)
            val w = dst.width()
            c.save()
            if (faceLeft) c.scale(-1f, 1f, cx, 0f)
            c.drawBitmap(sheet, Rect(f[0], f[1], f[0] + f[2], f[1] + f[3]), dst, pix)
            c.restore()
            if (mode == Mode.SLEEP) c.drawText("z z", cx + w * 0.4f, top + sizePx * 0.45f, txt.apply { color = Color.WHITE })
            txt.color = Color.BLACK
            // corações
            if (hearts > 0f) { heart.alpha = (hearts * 255).toInt().coerceIn(0, 255); c.drawText("♥", cx, top + sizePx * 0.4f - (1f - hearts) * 30 * d, heart) }
            // balão de fala
            bubble?.let { t ->
                // quebra em linhas para caber na largura da janela
                val maxW = width - 20 * d
                val lines = mutableListOf<String>(); var cur = ""
                t.split(' ').forEach { wd -> val tryL = if (cur.isEmpty()) wd else "$cur $wd"; if (txt.measureText(tryL) > maxW && cur.isNotEmpty()) { lines += cur; cur = wd } else cur = tryL }
                if (cur.isNotEmpty()) lines += cur
                val lh = 15 * d
                val tw = (lines.maxOf { txt.measureText(it) } + 16 * d).coerceAtMost(width - 4 * d)
                val r = RectF(cx - tw / 2, 2 * d, cx + tw / 2, 2 * d + 9 * d + lh * lines.size)
                c.drawRoundRect(r, 12 * d, 12 * d, bub)
                lines.forEachIndexed { i, l -> c.drawText(l, cx, 2 * d + 16 * d + i * lh, txt) }
            }
        }
    }

    private val gestures = GestureDetector(s, object : GestureDetector.SimpleOnGestureListener() {
        override fun onDown(e: MotionEvent) = true
        override fun onSingleTapUp(e: MotionEvent): Boolean { react(); return true }
        override fun onDoubleTap(e: MotionEvent): Boolean { say(listOf("Que fome…", "Bora brincar?", "Hehe", "Me leva no labirinto!", "Bora um desafio?").random()); jump(); return true }
        override fun onLongPress(e: MotionEvent) { if (!grabbed) leave() }
    })

    private var downX = 0f; private var downY = 0f; private var startX = 0; private var startY = 0
    private val h = Handler(Looper.getMainLooper())
    private var last = System.currentTimeMillis()
    private var frameAcc = 0f

    init {
        view.setOnTouchListener { _, e ->
            gestures.onTouchEvent(e)
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { downX = e.rawX; downY = e.rawY; startX = lp.x; startY = lp.y }
                MotionEvent.ACTION_MOVE -> if (grabbed || hypot(e.rawX - downX, e.rawY - downY) > 14 * d) {
                    grabbed = true; mode = Mode.CARRIED; anim = if (kind.has("hit")) "hit" else "idle"
                    lp.x = startX + (e.rawX - downX).toInt(); lp.y = startY + (e.rawY - downY).toInt()
                    px = lp.x.toFloat(); py = lp.y.toFloat(); tx = px; ty = py
                    runCatching { wm.updateViewLayout(view, lp) }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> if (grabbed) {
                    grabbed = false; mode = Mode.IDLE; modeUntil = now() + 1200; hop = 26 * d
                    say(listOf("Ei!", "Uou!", "De novo!", "Me solta!").random())
                }
            }
            true
        }
    }

    private fun now() = System.currentTimeMillis()

    private val tick = object : Runnable {
        override fun run() {
            val t = now(); val dt = ((t - last) / 1000f).coerceAtMost(0.1f); last = t
            step(t, dt)
            view.invalidate()
            if (shown) h.postDelayed(this, 33)
        }
    }

    private fun nightNow(): Boolean { val hr = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY); return hr >= 23 || hr < 6 }

    private fun battery(): Int = runCatching {
        (s.getSystemService(Context.BATTERY_SERVICE) as android.os.BatteryManager).getIntProperty(android.os.BatteryManager.BATTERY_PROPERTY_CAPACITY)
    }.getOrDefault(100)

    /** Ideia 1: o bicho reage ao estado do celular (bateria e hora). */
    private fun checkPhone(t: Long) {
        if (t < nextCheck) return
        nextCheck = t + 45_000
        if (mode == Mode.CARRIED || mode == Mode.LEAVING) return
        val b = battery()
        when {
            b in 1..15 -> { anim = if (kind.has("hit")) "hit" else "idle"; frameAcc = 0f; mode = Mode.SPECIAL; modeUntil = t + 1400
                say(listOf("Bateria em $b%! Me carrega!", "Tô ficando fraco… $b%", "Tomada, rápido!").random()) }
            nightNow() && Random.nextInt(3) == 0 -> { mode = Mode.SLEEP; modeUntil = t + 20_000; say("Já tá tarde… vai dormir também") }
        }
    }

    private fun step(t: Long, dt: Float) {
        if (hearts > 0f) hearts = (hearts - dt * 0.8f).coerceAtLeast(0f)
        if (hop > 0f) hop = (hop - dt * 140 * d).coerceAtLeast(0f)
        if (bubble != null && t > bubbleUntil) bubble = null
        checkPhone(t)
        val speed = 60 * d // pixels por segundo
        when (mode) {
            Mode.CARRIED -> { frameAcc += dt * 10; frame = frameAcc.toInt() }
            Mode.LEAVING -> { frameAcc += dt * 10; frame = frameAcc.toInt().coerceAtMost((kind.anims["death"]?.size ?: 1) - 1); if (t > modeUntil) remove() }
            Mode.SPECIAL -> { frameAcc += dt * 12; frame = frameAcc.toInt(); if (t > modeUntil) { mode = Mode.IDLE; anim = "idle"; modeUntil = t + 1500 } }
            Mode.SLEEP -> { anim = if (kind.has("breathing")) "breathing" else "idle"; if (t > modeUntil) { mode = Mode.IDLE; say("*bocejo*") } }
            Mode.IDLE -> {
                anim = if (kind.has("idle")) "idle" else "breathing"
                frameAcc += dt * 9; frame = frameAcc.toInt()
                if (t > modeUntil) {
                    // decide o que fazer: andar (mais comum), dormir de vez em quando (mais à noite)
                    when (Random.nextInt(if (nightNow()) 4 else 10)) {
                        0 -> { mode = Mode.SLEEP; modeUntil = t + Random.nextLong(6000, 14000) }
                        else -> {
                            tx = Random.nextInt(0, (dm.widthPixels - win).coerceAtLeast(1)).toFloat()
                            ty = (dm.heightPixels * Random.nextDouble(0.15, 0.8)).toFloat()
                            mode = Mode.WALK
                        }
                    }
                }
            }
            Mode.WALK -> {
                val dx = tx - px; val dy = ty - py; val dist = hypot(dx, dy)
                if (dist < 4f) { mode = Mode.IDLE; modeUntil = t + Random.nextLong(1500, 5000); return }
                anim = "run"
                if (abs(dx) > 2f) faceLeft = dx < 0
                val m = minOf(dist, speed * dt)
                px += dx / dist * m; py += dy / dist * m
                frameAcc += dt * 12; frame = frameAcc.toInt()
                lp.x = px.toInt(); lp.y = py.toInt()
                runCatching { wm.updateViewLayout(view, lp) }
            }
        }
    }

    private fun say(t: String) { bubble = t; bubbleUntil = now() + 2400 }
    private fun jump() { hop = 30 * d }

    private fun special(ms: Long) {
        anim = if (kind.has("attack")) "attack" else "idle"; frameAcc = 0f; mode = Mode.SPECIAL; modeUntil = now() + ms
    }

    /** Tocou nele: pula, solta coração e às vezes faz o golpe do jogo. */
    private fun react() {
        hearts = 1f; jump()
        if (Random.nextBoolean()) {
            special(1400); say(listOf("Olha isso!", "Toma!", "Hyaa!").random())
        } else {
            mode = Mode.IDLE; modeUntil = now() + 1500
            say(listOf("Oi!", "Hehe", "Cócegas!", "${kind.name}!", "Tô com tédio também").random())
        }
    }

    fun celebrate(msg: String) { hearts = 1f; jump(); special(1600); say(msg) }

    private fun leave() {
        if (mode == Mode.LEAVING) return
        say("Tchau!")
        if (kind.has("death")) { anim = "death"; frameAcc = 0f; mode = Mode.LEAVING; modeUntil = now() + 1300 }
        else h.postDelayed({ remove() }, 700)
    }

    fun show() {
        if (shown) return
        runCatching { wm.addView(view, lp); shown = true; say("Oi! Sou o ${kind.name}"); h.post(tick) }
    }

    fun remove() {
        if (!shown) return
        shown = false; h.removeCallbacksAndMessages(null)
        runCatching { wm.removeView(view) }
        onGone(this)
    }
}
