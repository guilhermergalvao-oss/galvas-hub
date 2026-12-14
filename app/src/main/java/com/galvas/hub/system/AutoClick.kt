package com.galvas.hub.system

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.TextView
import androidx.compose.runtime.mutableStateOf
import kotlinx.coroutines.*
import org.json.JSONArray
import org.json.JSONObject
import kotlin.coroutines.resume

/** Um passo de macro. */
data class MacroStep(
    val type: String,            // tap, swipe, wait, app, back, home, recents, notifications
    val x: Float = 0f, val y: Float = 0f, val x2: Float = 0f, val y2: Float = 0f,
    val ms: Long = 500, val pkg: String = "", val label: String = "",
) {
    fun json() = JSONObject().put("type", type).put("x", x.toDouble()).put("y", y.toDouble()).put("x2", x2.toDouble()).put("y2", y2.toDouble())
        .put("ms", ms).put("pkg", pkg).put("label", label)
    fun describe(): String = when (type) {
        "tap" -> "Tocar em ${x.toInt()}, ${y.toInt()}"
        "swipe" -> "Arrastar de ${x.toInt()},${y.toInt()} até ${x2.toInt()},${y2.toInt()}"
        "wait" -> "Esperar ${"%.1f".format(ms / 1000.0)} s"
        "app" -> "Abrir ${label.ifBlank { pkg }}"
        "back" -> "Voltar"
        "home" -> "Ir para a tela inicial"
        "recents" -> "Abrir apps recentes"
        "notifications" -> "Abrir notificações"
        else -> type
    }
    companion object {
        fun from(o: JSONObject) = MacroStep(o.getString("type"), o.optDouble("x").toFloat(), o.optDouble("y").toFloat(),
            o.optDouble("x2").toFloat(), o.optDouble("y2").toFloat(), o.optLong("ms", 500), o.optString("pkg"), o.optString("label"))
    }
}

data class Macro(val id: Long, val name: String, val steps: List<MacroStep>, val repeat: Int = 1)

object Macros {
    fun load(ctx: Context): List<Macro> {
        val a = JSONArray(ctx.getSharedPreferences("hub", 0).getString("macros", "[]"))
        return (0 until a.length()).map { i ->
            val o = a.getJSONObject(i); val s = o.getJSONArray("steps")
            Macro(o.getLong("id"), o.getString("name"), (0 until s.length()).map { MacroStep.from(s.getJSONObject(it)) }, o.optInt("repeat", 1))
        }
    }
    fun save(ctx: Context, list: List<Macro>) = ctx.getSharedPreferences("hub", 0).edit().putString("macros", JSONArray().apply {
        list.forEach { m -> put(JSONObject().put("id", m.id).put("name", m.name).put("repeat", m.repeat).put("steps", JSONArray().apply { m.steps.forEach { put(it.json()) } })) }
    }.toString()).apply()
}

/**
 * Auto clique e macros. Usa o serviço de acessibilidade do Galvas Hub (o mesmo do volume por app),
 * que precisa estar ligado. Os toques são "de mentira" (gestos do sistema), então funcionam em qualquer app.
 */
object AutoClick {
    val running = mutableStateOf(false)
    val status = mutableStateOf("")
    private var job: Job? = null
    /** Roda fora da tela do app, então continua mesmo se você sair do Galvas Hub. */
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var target: TargetOverlay? = null

    private fun svc(): AccessibilityService? = AppVolumeService.instance

    fun available() = svc() != null

    suspend fun tap(x: Float, y: Float, hold: Long = 40): Boolean = gesture(Path().apply { moveTo(x, y) }, hold)
    suspend fun swipe(x: Float, y: Float, x2: Float, y2: Float, ms: Long = 350): Boolean =
        gesture(Path().apply { moveTo(x, y); lineTo(x2, y2) }, ms.coerceAtLeast(50))

    private suspend fun gesture(path: Path, ms: Long): Boolean {
        val s = svc() ?: return false
        val g = GestureDescription.Builder().addStroke(GestureDescription.StrokeDescription(path, 0, ms)).build()
        return suspendCancellableCoroutine { c ->
            val ok = s.dispatchGesture(g, object : AccessibilityService.GestureResultCallback() {
                override fun onCompleted(d: GestureDescription?) { if (c.isActive) c.resume(true) }
                override fun onCancelled(d: GestureDescription?) { if (c.isActive) c.resume(false) }
            }, null)
            if (!ok && c.isActive) c.resume(false)
        }
    }

    // ---------- alvo flutuante (mira) ----------

    fun showTarget(ctx: Context, onMoved: (Float, Float) -> Unit = { _, _ -> }) {
        val s = svc() ?: return
        if (target == null) target = TargetOverlay(s, onMoved)
        target?.show()
    }
    fun hideTarget() { target?.hide(); target = null }
    fun targetPos(): PointF? = target?.center()

    /** Clica sem parar no alvo, a cada [intervalMs], até [count] vezes (0 = sem limite). */
    fun startClicking(intervalMs: Long, count: Int) {
        val p = targetPos() ?: return
        stop()
        running.value = true
        target?.setPassThrough(true)
        showStop()
        job = scope.launch {
            var n = 0
            while (isActive && (count == 0 || n < count)) {
                val c = targetPos() ?: p
                tap(c.x, c.y); n++
                status.value = "Cliques: $n"
                delay(intervalMs.coerceAtLeast(30))
            }
            finish()
        }
    }

    fun runMacro(ctx: Context, m: Macro) {
        stop()
        running.value = true
        showStop()
        job = scope.launch {
            repeat(if (m.repeat <= 0) Int.MAX_VALUE else m.repeat) { r ->
                m.steps.forEachIndexed { i, st ->
                    if (!isActive) return@launch
                    status.value = "${m.name}: passo ${i + 1}/${m.steps.size}" + if (m.repeat != 1) " (rodada ${r + 1})" else ""
                    runStep(ctx.applicationContext, st)
                }
            }
            finish()
        }
    }

    private suspend fun runStep(ctx: Context, st: MacroStep) {
        val s = svc()
        when (st.type) {
            "tap" -> tap(st.x, st.y)
            "swipe" -> swipe(st.x, st.y, st.x2, st.y2, st.ms)
            "wait" -> delay(st.ms)
            "app" -> ctx.packageManager.getLaunchIntentForPackage(st.pkg)?.let { ctx.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            "back" -> s?.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
            "home" -> s?.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME)
            "recents" -> s?.performGlobalAction(AccessibilityService.GLOBAL_ACTION_RECENTS)
            "notifications" -> s?.performGlobalAction(AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS)
        }
        if (st.type != "wait") delay(250) // pequena pausa para a tela reagir
    }

    private var stopBtn: View? = null

    /** Botão "Parar" flutuante no topo enquanto roda (a mira fica sem toque para não atrapalhar os cliques). */
    private fun showStop() {
        val s = svc() ?: return
        if (stopBtn != null) return
        val wm = s.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val d = s.resources.displayMetrics.density
        val tv = TextView(s).apply {
            text = "■  Parar"; setTextColor(Color.BLACK); textSize = 15f
            setPadding((22 * d).toInt(), (10 * d).toInt(), (22 * d).toInt(), (10 * d).toInt())
            background = GradientDrawable().apply { cornerRadius = 40 * d; setColor(Color.WHITE) }
            setOnClickListener { stop() }
        }
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY, WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT,
        ).apply { gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL; y = (48 * d).toInt() }
        runCatching { wm.addView(tv, lp); stopBtn = tv }
    }

    private fun hideStop() {
        val v = stopBtn ?: return
        val s = svc()
        if (s != null) runCatching { (s.getSystemService(Context.WINDOW_SERVICE) as WindowManager).removeView(v) }
        stopBtn = null
    }

    private fun finish() { running.value = false; target?.setPassThrough(false); status.value = ""; hideStop() }

    fun stop() { job?.cancel(); job = null; finish() }
}

/** Mira arrastável + botão de parar, desenhada por cima de tudo. */
@SuppressLint("ClickableViewAccessibility")
private class TargetOverlay(private val s: AccessibilityService, private val onMoved: (Float, Float) -> Unit) {
    private val wm = s.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val size = (64 * s.resources.displayMetrics.density).toInt()
    private val lp = WindowManager.LayoutParams(
        size, size, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
        PixelFormat.TRANSLUCENT,
    ).apply {
        gravity = Gravity.TOP or Gravity.START
        val dm = s.resources.displayMetrics
        x = dm.widthPixels / 2 - size / 2; y = dm.heightPixels / 2 - size / 2
    }
    private val view = object : View(s) {
        val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = size * 0.06f; color = Color.WHITE }
        val glow = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x553B9BFF }
        val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF3B9BFF.toInt() }
        override fun onDraw(c: Canvas) {
            val r = width / 2f
            c.drawCircle(r, r, r * 0.95f, glow)
            c.drawCircle(r, r, r * 0.7f, ring)
            c.drawLine(r, r * 0.15f, r, r * 0.55f, ring); c.drawLine(r, r * 1.45f, r, r * 1.85f, ring)
            c.drawLine(r * 0.15f, r, r * 0.55f, r, ring); c.drawLine(r * 1.45f, r, r * 1.85f, r, ring)
            c.drawCircle(r, r, r * 0.14f, dot)
        }
    }
    private var shown = false

    init {
        var sx = 0f; var sy = 0f; var ox = 0; var oy = 0
        view.setOnTouchListener { _, e ->
            when (e.action) {
                MotionEvent.ACTION_DOWN -> { sx = e.rawX; sy = e.rawY; ox = lp.x; oy = lp.y }
                MotionEvent.ACTION_MOVE -> {
                    lp.x = ox + (e.rawX - sx).toInt(); lp.y = oy + (e.rawY - sy).toInt()
                    runCatching { wm.updateViewLayout(view, lp) }
                }
                MotionEvent.ACTION_UP -> center().let { onMoved(it.x, it.y) }
            }
            true
        }
    }

    fun center() = PointF(lp.x + size / 2f, lp.y + size / 2f)

    fun setPassThrough(on: Boolean) {
        lp.flags = if (on) lp.flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE else lp.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE.inv()
        view.alpha = if (on) 0.45f else 1f
        if (shown) runCatching { wm.updateViewLayout(view, lp) }
    }

    fun show() { if (!shown) runCatching { wm.addView(view, lp); shown = true } }
    fun hide() { if (shown) runCatching { wm.removeView(view) }; shown = false }
}
