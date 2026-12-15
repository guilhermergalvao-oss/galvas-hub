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
 * Um bicho do jogo do labirinto, com a folha de sprites já organizada:
 * grade de [cols] colunas; cada linha de [rows] é uma animação ("baixo", "direita", "esquerda", "cima", e extras).
 */
data class PetKind(
    val id: String, val name: String, val file: String, val cols: Int, val rows: Int,
    val anims: Map<String, Int>,        // nome da animação -> linha
    val frames: Map<String, Int>,       // quantos quadros cada linha tem (padrão = cols)
    val extras: List<String>,           // animações especiais (aparecem quando você toca nele)
    val scale: Float = 1f,
    val floats: Boolean = false,        // fantasmas flutuam em vez de andar
)

object PetCatalog {
    /** Lê assets/pets/index.json (gerado a partir das folhas de sprites do jogo). */
    fun all(ctx: Context): List<PetKind> = runCatching {
        val o = JSONObject(ctx.assets.open("pets/index.json").bufferedReader().readText())
        val a = o.getJSONArray("pets")
        (0 until a.length()).map { i ->
            val p = a.getJSONObject(i)
            val an = p.getJSONObject("anims"); val fr = p.optJSONObject("frames")
            PetKind(
                p.getString("id"), p.getString("name"), p.getString("file"), p.getInt("cols"), p.getInt("rows"),
                an.keys().asSequence().associateWith { an.getInt(it) },
                fr?.keys()?.asSequence()?.associateWith { fr.getInt(it) } ?: emptyMap(),
                p.optJSONArray("extras")?.let { e -> (0 until e.length()).map { e.getString(it) } } ?: emptyList(),
                p.optDouble("scale", 1.0).toFloat(), p.optBoolean("floats", false),
            )
        }
    }.getOrDefault(emptyList())

    fun sheet(ctx: Context, k: PetKind): Bitmap? = runCatching {
        ctx.assets.open("pets/${k.file}").use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inScaled = false }) }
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
        val all = PetCatalog.all(ctx)
        if (all.isEmpty()) return "Ainda não tem bichos instalados no app."
        if (live.size >= MAX) { live.removeAt(0).remove() }
        val used = live.map { it.kind.id }.toSet()
        val k = all.filter { it.id !in used }.ifEmpty { all }.random()
        val sheet = PetCatalog.sheet(ctx, k) ?: return "Não consegui abrir o desenho do ${k.name}."
        live += PetWindow(s, k, sheet) { live.remove(it) }.also { it.show() }
        return "${k.name} apareceu!"
    }

    fun clear() { live.toList().forEach { it.remove() }; live.clear() }
}

@SuppressLint("ClickableViewAccessibility", "ViewConstructor")
private class PetWindow(
    private val s: AccessibilityService, val kind: PetKind, private val sheet: Bitmap, private val onGone: (PetWindow) -> Unit,
) {
    private val wm = s.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val dm = s.resources.displayMetrics
    private val d = dm.density
    private val rows = kind.rows
    private fun cellW() = sheet.width / kind.cols
    private val sizePx = (88 * d * kind.scale).toInt()
    private val win = (sizePx * 1.9f).toInt()     // janela um pouco maior que o bicho (cabe o balão de fala)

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
    private var anim = "baixo"; private var frame = 0
    private var tx = lp.x.toFloat(); private var ty = lp.y.toFloat()
    private var px = lp.x.toFloat(); private var py = lp.y.toFloat()
    private var mode = Mode.IDLE; private var modeUntil = 0L
    private var bubble: String? = null; private var bubbleUntil = 0L
    private var hearts = 0f; private var hop = 0f
    private var grabbed = false
    private var shown = false
    private enum class Mode { IDLE, WALK, SLEEP, SPECIAL, CARRIED }

    private val view = object : View(s) {
        val pix = Paint().apply { isFilterBitmap = false; isAntiAlias = false }   // pixel art nítida
        val shadow = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x55000000 }
        val bub = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
        val txt = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK; textSize = 12 * d; typeface = Typeface.DEFAULT_BOLD; textAlign = Paint.Align.CENTER }
        val heart = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFF4D7A.toInt(); textSize = 18 * d; textAlign = Paint.Align.CENTER }
        override fun onDraw(c: Canvas) {
            val cx = width / 2f; val base = height * 0.92f
            // sombra no chão (some quando está no ar)
            val air = if (mode == Mode.CARRIED) 18 * d else hop + if (kind.floats) 10 * d else 0f
            val sw = sizePx * 0.55f * (1f - (air / (60 * d)).coerceIn(0f, 0.6f))
            c.drawOval(RectF(cx - sw / 2, base - 6 * d, cx + sw / 2, base + 3 * d), shadow)
            // quadro atual
            val row = kind.anims[anim] ?: kind.anims["baixo"] ?: 0
            val n = kind.frames[anim] ?: kind.cols
            val f = if (mode == Mode.SLEEP) 0 else frame % maxOf(1, n)
            val cw = cellW(); val ch = sheet.height / maxOf(1, rows)
            val src = Rect(f * cw, row * ch, (f + 1) * cw, (row + 1) * ch)
            val h = sizePx.toFloat(); val w = h * cw / ch
            val top = base - h - air
            c.drawBitmap(sheet, src, RectF(cx - w / 2, top, cx + w / 2, top + h), pix)
            if (mode == Mode.SLEEP) c.drawText("z z", cx + w * 0.4f, top + 8 * d, txt.apply { color = Color.WHITE })
            txt.color = Color.BLACK
            // corações
            if (hearts > 0f) { heart.alpha = (hearts * 255).toInt().coerceIn(0, 255); c.drawText("♥", cx, top - (1f - hearts) * 30 * d, heart) }
            // balão de fala
            bubble?.let { t ->
                val tw = txt.measureText(t) + 16 * d
                val r = RectF(cx - tw / 2, 2 * d, cx + tw / 2, 26 * d)
                c.drawRoundRect(r, 12 * d, 12 * d, bub); c.drawText(t, cx, 19 * d, txt)
            }
        }
    }

    private val gestures = GestureDetector(s, object : GestureDetector.SimpleOnGestureListener() {
        override fun onDown(e: MotionEvent) = true
        override fun onSingleTapUp(e: MotionEvent): Boolean { react(); return true }
        override fun onDoubleTap(e: MotionEvent): Boolean { say(listOf("Que fome…", "Bora brincar?", "Hehe", "Me leva no labirinto!").random()); jump(); return true }
        override fun onLongPress(e: MotionEvent) { if (!grabbed) { say("Tchau!"); h.postDelayed({ remove() }, 700) } }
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
                    grabbed = true; mode = Mode.CARRIED; anim = "baixo"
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

    private fun step(t: Long, dt: Float) {
        if (hearts > 0f) hearts = (hearts - dt * 0.8f).coerceAtLeast(0f)
        if (hop > 0f) hop = (hop - dt * 140 * d).coerceAtLeast(0f)
        if (bubble != null && t > bubbleUntil) bubble = null
        val speed = 70 * d // pixels por segundo
        when (mode) {
            Mode.CARRIED -> { frameAcc += dt * 10; frame = frameAcc.toInt() }
            Mode.SPECIAL -> { frameAcc += dt * 8; frame = frameAcc.toInt(); if (t > modeUntil) { mode = Mode.IDLE; anim = "baixo"; modeUntil = t + 1500 } }
            Mode.SLEEP -> if (t > modeUntil) { mode = Mode.IDLE; say("*bocejo*") }
            Mode.IDLE -> {
                frame = 0
                if (t > modeUntil) {
                    // decide o que fazer: andar (mais comum), dormir de vez em quando
                    when (Random.nextInt(10)) {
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
                anim = if (abs(dx) > abs(dy)) (if (dx > 0) "direita" else "esquerda") else (if (dy > 0) "baixo" else "cima")
                val m = minOf(dist, speed * dt)
                px += dx / dist * m; py += dy / dist * m
                frameAcc += dt * 7; frame = frameAcc.toInt()
                lp.x = px.toInt(); lp.y = py.toInt()
                runCatching { wm.updateViewLayout(view, lp) }
            }
        }
    }

    private fun say(t: String) { bubble = t; bubbleUntil = now() + 2200 }
    private fun jump() { hop = 30 * d }

    /** Tocou nele: pula, solta coração e às vezes faz o golpe especial do jogo. */
    private fun react() {
        hearts = 1f; jump()
        if (kind.extras.isNotEmpty() && Random.nextBoolean()) {
            anim = kind.extras.random(); frameAcc = 0f; mode = Mode.SPECIAL; modeUntil = now() + 1600
            say(listOf("Olha isso!", "Poder especial!", "Toma!").random())
        } else {
            mode = Mode.IDLE; modeUntil = now() + 1500
            say(listOf("Oi!", "Hehe", "Cócegas!", "${kind.name}!", "To com tédio também").random())
        }
    }

    fun show() {
        if (shown) return
        runCatching { wm.addView(view, lp); shown = true; say("Oi!"); h.post(tick) }
    }

    fun remove() {
        if (!shown) return
        shown = false; h.removeCallbacksAndMessages(null)
        runCatching { wm.removeView(view) }
        onGone(this)
    }
}
