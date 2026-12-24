package com.galvas.cam.post

import android.content.Context
import android.graphics.*
import androidx.core.content.res.ResourcesCompat
import com.galvas.cam.R
import com.galvas.cam.core.Colors
import java.util.Random
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/** Adesivos desenhados por código: ficam nítidos em qualquer tamanho e mudam de cor com o post. */
class Stickers(ctx: Context) {
    private val anton = ResourcesCompat.getFont(ctx, R.font.anton) ?: Typeface.DEFAULT_BOLD
    private val bold = ResourcesCompat.getFont(ctx, R.font.archivo_extrabold) ?: Typeface.DEFAULT_BOLD
    private val semi = ResourcesCompat.getFont(ctx, R.font.archivo_semibold) ?: Typeface.DEFAULT
    private val hand = ResourcesCompat.getFont(ctx, R.font.sacramento) ?: Typeface.DEFAULT
    private val papers = LinkedHashMap<Pair<Long, Int>, Bitmap>()

    private fun paint(color: Int, block: Paint.() -> Unit = {}) = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply { this.color = color; block() }

    /** Papel amassado da cor pedida. */
    fun paper(color: Int, seed: Long): Bitmap = synchronized(papers) {
        papers.getOrPut(seed to color) {
            val w = 460; val h = 460
            val light = Colors.crumple(w, h, seed)
            val px = IntArray(w * h) { i ->
                val q = light[i] * 2f
                fun m(c: Int) = (if (q < 1f) c * (0.25f + 0.75f * q) else c + (255 - c) * (q - 1f) * 0.6f).toInt().coerceIn(0, 255)
                Color.rgb(m(Color.red(color)), m(Color.green(color)), m(Color.blue(color)))
            }
            Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888)
        }.also { while (papers.size > 8) papers.remove(papers.keys.first()) }
    }

    fun fillPaper(c: Canvas, b: RectF, color: Int, seed: Long) {
        val bmp = paper(color, seed)
        val s = maxOf(b.width() / bmp.width, b.height() / bmp.height)
        c.save(); c.clipRect(b); c.translate(b.left, b.top); c.scale(s, s)
        c.drawBitmap(bmp, 0f, 0f, paint(-1)); c.restore()
    }

    private fun star(cx: Float, cy: Float, r: Float, rot: Float, points: Int, inner: Float) = Path().apply {
        for (i in 0 until points * 2) {
            val a = rot + i * Math.PI.toFloat() / points - Math.PI.toFloat() / 2; val q = if (i % 2 == 0) r else r * inner
            val x = cx + cos(a) * q; val y = cy + sin(a) * q
            if (i == 0) moveTo(x, y) else lineTo(x, y)
        }
        close()
    }

    /** Estrelas de papel, uma grande e duas pequenas. */
    fun stars(c: Canvas, b: RectF, seed: Long) {
        val s = b.width(); val tex = paper(0xFFE9E4DA.toInt(), seed + 9)
        val list = listOf(Triple(0.42f, 0.30f, 0.30f), Triple(0.2f, 0.78f, 0.17f), Triple(0.74f, 0.74f, 0.16f))
        list.forEachIndexed { i, (x, y, r) ->
            val p = star(b.left + x * s, b.top + y * s, r * s, i * 0.35f + 0.1f, if (i == 2) 6 else 5, if (i == 2) 0.55f else 0.45f)
            c.drawPath(p, paint(0xFFE9E4DA.toInt()) { setShadowLayer(s * 0.03f, 0f, s * 0.015f, 0x66000000) })
            c.save(); c.clipPath(p); c.drawBitmap(tex, null, RectF(b.left, b.top, b.right, b.top + s), paint(-1)); c.restore()
        }
    }

    /** O quadrado de foco da câmera com o solzinho. */
    fun focus(c: Canvas, b: RectF) {
        val y = 0xFFFFD21F.toInt(); val line = paint(y) { style = Paint.Style.STROKE; strokeWidth = b.width() * 0.011f }
        val s = b.width() * 0.66f; val cy = b.centerY(); val q = RectF(b.left, cy - s / 2, b.left + s, cy + s / 2)
        c.drawRect(q, line)
        val t = s * 0.07f
        c.drawLine(q.centerX(), q.top, q.centerX(), q.top + t, line); c.drawLine(q.centerX(), q.bottom, q.centerX(), q.bottom - t, line)
        c.drawLine(q.left, cy, q.left + t, cy, line); c.drawLine(q.right, cy, q.right - t, cy, line)
        val x = b.left + b.width() * 0.88f; val sy = cy - s * 0.08f; val r = b.width() * 0.032f
        c.drawLine(x, b.top, x, sy - r * 3.2f, line); c.drawLine(x, sy + r * 3.2f, x, b.bottom, line)
        c.drawCircle(x, sy, r, paint(y))
        for (i in 0 until 8) { val a = i * 0.785398f; c.drawLine(x + cos(a) * r * 1.6f, sy + sin(a) * r * 1.6f, x + cos(a) * r * 2.3f, sy + sin(a) * r * 2.3f, line) }
    }

    /** Botões de modo do celular: os três primeiros escuros, o último ligado. */
    fun pills(c: Canvas, b: RectF, names: List<String>) {
        val gap = b.height() * 0.045f; val h = (b.height() - gap * (names.size - 1)) / names.size
        names.forEachIndexed { i, name ->
            val on = i == names.lastIndex
            val r = RectF(b.left, b.top + i * (h + gap), b.right, b.top + i * (h + gap) + h)
            c.drawRoundRect(r, h * 0.42f, h * 0.42f, paint(if (on) 0xF2F7F5F3.toInt() else 0xE0262322.toInt()))
            val fg = if (on) 0xFF141212.toInt() else -1
            val ix = r.left + h * 0.5f; val iy = r.centerY(); val k = h * 0.15f
            when (i) {
                0 -> { // lua
                    val moon = Path().apply { addCircle(ix, iy, k, Path.Direction.CW) }
                    moon.op(Path().apply { addCircle(ix + k * 0.62f, iy - k * 0.45f, k * 0.92f, Path.Direction.CW) }, Path.Op.DIFFERENCE)
                    c.drawPath(moon, paint(fg))
                }
                1 -> { // pessoa
                    c.drawCircle(ix, iy - k * 0.5f, k * 0.48f, paint(fg))
                    c.drawRoundRect(RectF(ix - k * 0.85f, iy + k * 0.15f, ix + k * 0.85f, iy + k), k * 0.5f, k * 0.5f, paint(fg))
                }
                2 -> { // cama
                    c.drawRoundRect(RectF(ix - k, iy, ix + k, iy + k * 0.6f), k * 0.2f, k * 0.2f, paint(fg))
                    c.drawRoundRect(RectF(ix - k, iy - k * 0.7f, ix - k * 0.72f, iy + k), k * 0.1f, k * 0.1f, paint(fg))
                    c.drawRoundRect(RectF(ix - k * 0.5f, iy - k * 0.5f, ix + k * 0.8f, iy - k * 0.12f), k * 0.18f, k * 0.18f, paint(fg))
                }
                else -> c.drawPath(star(ix, iy, k * 1.1f, 0f, 4, 0.36f), paint(fg))
            }
            for (d in -1..1) c.drawCircle(r.right - h * 0.5f + d * h * 0.1f, iy, h * 0.028f, paint(fg) { alpha = 190 })
            val p = paint(fg) { typeface = semi; textAlign = Paint.Align.CENTER }
            fit(p, name, r.width() - h * 1.75f, h * 0.23f)
            c.drawText(name, r.centerX(), if (on) iy + p.textSize * 0.08f else iy + p.textSize * 0.35f, p)
            if (on) c.drawText("Ligado", r.centerX(), iy + p.textSize * 1.05f, paint(fg) { typeface = semi; textAlign = Paint.Align.CENTER; textSize = h * 0.15f; alpha = 150 })
        }
    }

    /** Amostra de cor em papel rasgado, com o código da cor de verdade do post. */
    fun swatch(c: Canvas, b: RectF, color: Int, name: String, seed: Long) {
        val r = Random(seed); val n = 9; val j = b.width() * 0.035f
        val path = Path()
        fun go(x: Float, y: Float) = if (path.isEmpty) path.moveTo(x, y) else path.lineTo(x + (r.nextFloat() - 0.5f) * j, y + (r.nextFloat() - 0.5f) * j)
        for (i in 0..n) go(b.left + b.width() * i / n, b.top + sin(i * 0.9f + seed % 5) * j)
        for (i in 1..n) go(b.right + sin(i * 0.8f) * j, b.top + b.height() * i / n)
        for (i in n - 1 downTo 0) go(b.left + b.width() * i / n, b.bottom + sin(i * 1.1f) * j)
        for (i in n - 1 downTo 1) go(b.left + sin(i * 0.7f + 2) * j, b.top + b.height() * i / n)
        path.close()
        c.drawPath(path, paint(Colors.PAPER) { setShadowLayer(16f, 0f, 8f, 0x73000000) })
        c.save(); c.clipPath(path)
        val wide = RectF(b.left - j * 2, b.top - j * 2, b.right + j * 2, b.bottom + j * 2)
        val split = b.top + b.height() * 0.62f
        fillPaper(c, RectF(wide.left, split, wide.right, wide.bottom), 0xFFDEE3E8.toInt(), seed + 3)
        fillPaper(c, RectF(wide.left, wide.top, wide.right, split), color, seed)
        val pad = b.width() * 0.09f
        val p = paint(Colors.INK) { typeface = bold }
        fit(p, name.uppercase(), b.width() - pad * 2, b.height() * 0.105f)
        c.drawText(name.uppercase(), b.left + pad, split + b.height() * 0.145f, p)
        c.drawText("#%06X".format(color and 0xFFFFFF), b.left + pad, split + b.height() * 0.255f, paint(Colors.INK) { typeface = bold; textSize = b.height() * 0.085f })
        c.restore()
    }

    /** Tampinha de metal com o texto que você quiser. */
    fun cap(c: Canvas, b: RectF, color: Int, text: String) {
        val cx = b.centerX(); val cy = b.centerY(); val r = b.width() / 2
        val teeth = 21
        val edge = Path().apply {
            for (i in 0..teeth * 8) {
                val a = i * 6.2832f / (teeth * 8); val q = r * (0.965f + 0.035f * cos(a * teeth))
                if (i == 0) moveTo(cx + q, cy) else lineTo(cx + cos(a) * q, cy + sin(a) * q)
            }
            close()
        }
        c.drawPath(edge, paint(0xFF9A9A9A.toInt()) { setShadowLayer(r * 0.12f, 0f, r * 0.06f, 0x80000000.toInt()) })
        c.drawPath(edge, paint(-1) { shader = SweepGradient(cx, cy, intArrayOf(0xFFE8E8E8.toInt(), 0xFF7D7D7D.toInt(), 0xFFF5F5F5.toInt(), 0xFF8A8A8A.toInt(), 0xFFE8E8E8.toInt()), null) })
        for (i in 0 until teeth) {
            val a = (i + 0.5f) * 6.2832f / teeth
            c.drawLine(cx + cos(a) * r * 0.82f, cy + sin(a) * r * 0.82f, cx + cos(a) * r * 0.93f, cy + sin(a) * r * 0.93f, paint(0x99444444.toInt()) { strokeWidth = r * 0.03f; strokeCap = Paint.Cap.ROUND })
        }
        c.drawCircle(cx, cy, r * 0.8f, paint(-1) { shader = LinearGradient(cx - r, cy - r, cx + r, cy + r, 0xFFFAFAFA.toInt(), 0xFFB9B9BB.toInt(), Shader.TileMode.CLAMP) })
        c.drawCircle(cx, cy, r * 0.8f, paint(0x40000000) { style = Paint.Style.STROKE; strokeWidth = r * 0.025f })
        val ink = if (Colors.luma(color) > 0.62f) Colors.INK else color
        val lines = text.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }.let { if (it.size <= 2) it else listOf(it.take(it.size / 2).joinToString(" "), it.drop(it.size / 2).joinToString(" ")) }
        val p = paint(ink) { typeface = anton; textAlign = Paint.Align.CENTER }
        lines.maxByOrNull { it.length }?.let { fit(p, it, r * 1.25f, r * if (lines.size > 1) 0.56f else 0.72f) }
        val lh = p.textSize * 1.02f
        lines.forEachIndexed { i, s -> c.drawText(s, cx, cy + p.textSize * 0.4f + (i - (lines.size - 1) / 2f) * lh, p) }
    }

    fun title(c: Canvas, b: RectF, text: String, color: Int) {
        val p = paint(color) { typeface = anton; textAlign = Paint.Align.CENTER }
        fit(p, text, b.width(), b.height())
        val m = Rect(); p.getTextBounds(text, 0, text.length, m)
        c.drawText(text, b.centerX(), b.top - m.top, p)
    }

    fun script(c: Canvas, b: RectF, text: String, color: Int) {
        val p = paint(color) { typeface = hand; textAlign = Paint.Align.CENTER; setShadowLayer(8f, 0f, 2f, if (Colors.luma(color) > 0.5f) 0x80000000.toInt() else 0) }
        fit(p, text, b.width(), b.height() * 0.95f)
        c.drawText(text, b.centerX(), b.centerY() + p.textSize * 0.3f, p)
    }

    /** Diminui a letra até o texto caber na largura. */
    private fun fit(p: Paint, text: String, width: Float, max: Float) {
        p.textSize = max
        val w = p.measureText(text)
        if (w > width) p.textSize = max * width / w
    }
}
