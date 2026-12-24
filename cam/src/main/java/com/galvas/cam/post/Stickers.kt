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
    private val marker = ResourcesCompat.getFont(ctx, R.font.marker) ?: Typeface.DEFAULT_BOLD
    private val gochi = ResourcesCompat.getFont(ctx, R.font.gochi) ?: Typeface.DEFAULT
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

    fun star(cx: Float, cy: Float, r: Float, rot: Float, points: Int, inner: Float) = Path().apply {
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


    // ---------------- formas de recorte ----------------
    fun shape(kind: Shape, b: RectF): Path = when (kind) {
        Shape.Star -> star(b.centerX(), b.centerY() + b.height() * 0.04f, b.width() * 0.53f, 0.06f, 5, 0.42f)
        Shape.Puzzle -> {
            val p = b.width() * 0.2f; val body = RectF(b.left + p, b.top + p, b.right - p, b.bottom - p); val r = p / 1.55f
            fun ring(x: Float, y: Float) = Path().apply { addCircle(x, y, r, Path.Direction.CW) }
            Path().apply {
                addRoundRect(body, p * 0.16f, p * 0.16f, Path.Direction.CW)
                op(ring(body.right + r * 0.55f, body.centerY()), Path.Op.UNION); op(ring(body.left - r * 0.55f, body.centerY()), Path.Op.UNION)
                op(ring(body.centerX(), body.top + r * 0.55f), Path.Op.DIFFERENCE); op(ring(body.centerX(), body.bottom - r * 0.55f), Path.Op.DIFFERENCE)
            }
        }
        Shape.Round -> Path().apply { addRoundRect(b, b.height() * 0.12f, b.height() * 0.12f, Path.Direction.CW) }
    }
    fun hole(c: Canvas, b: RectF, kind: Shape, color: Int) = c.drawPath(shape(kind, b), paint(color))

    /** Tecido xadrez da cor do post. */
    fun plaid(c: Canvas, b: RectF, color: Int) {
        val dark = mix(color, 0xFF0D1220.toInt(), 0.72f); val lite = mix(color, 0xFFD8C49A.toInt(), 0.6f)
        c.save(); c.clipRect(b); c.drawRect(b, paint(dark))
        val s = b.width() / 7f
        for (v in listOf(true, false)) for (i in -1..12) {
            fun band(o: Float, w: Float, col: Int, a: Int) { val q = i * s + o * s; if (v) c.drawRect(b.left + q, b.top, b.left + q + w * s, b.bottom, paint(col) { alpha = a }) else c.drawRect(b.left, b.top + q, b.right, b.top + q + w * s, paint(col) { alpha = a }) }
            band(0f, 0.34f, lite, 105); band(0.42f, 0.05f, lite, 150); band(-0.13f, 0.05f, lite, 150); band(0.66f, 0.12f, 0xFF000000.toInt(), 90)
        }
        val t = paint(0x18FFFFFF) { strokeWidth = 1.2f }
        var x = b.left; while (x < b.right + b.height()) { c.drawLine(x, b.top, x - b.height(), b.bottom, t); x += 7f }
        c.restore()
    }

    private fun mix(a: Int, b: Int, t: Float): Int { fun q(s: Int) = ((a shr s and 255) * (1 - t) + (b shr s and 255) * t).toInt()
        return Color.rgb(q(16), q(8), q(0)) }

    private fun picture(c: Canvas, s: Shot?, r: RectF, round: Float, fallback: Int) {
        val p = Path().apply { addRoundRect(r, round, round, Path.Direction.CW) }
        c.save(); c.clipPath(p)
        if (s == null) c.drawPaint(paint(fallback)) else {
            val k = maxOf(r.width() / s.bitmap.width, r.height() / s.bitmap.height)
            val w = r.width() / k; val h = r.height() / k
            val x = (s.fx * s.bitmap.width - w / 2).coerceIn(0f, s.bitmap.width - w); val y = (s.fy * s.bitmap.height - h / 2).coerceIn(0f, s.bitmap.height - h)
            c.drawBitmap(s.bitmap, Matrix().apply { setRectToRect(RectF(x, y, x + w, y + h), r, Matrix.ScaleToFit.FILL) }, paint(-1))
        }
        c.restore()
    }

    // ---------------- adesivos das referências ----------------
    private fun cut(text: String, p: Paint, w: Float): String { if (p.measureText(text) <= w) return text; var n = text.length; while (n > 1 && p.measureText(text.take(n) + "…") > w) n--; return text.take(n) + "…" }

    private fun controls(c: Canvas, cx: Float, cy: Float, s: Float) {
        val p = paint(-1)
        for (d in listOf(-1, 1)) for (j in 0..1) { val x = cx + d * (s * 2.1f + j * s * 0.75f); c.drawPath(Path().apply { moveTo(x + d * s * 0.75f, cy); lineTo(x, cy - s * 0.5f); lineTo(x, cy + s * 0.5f); close() }, p) }
        for (d in listOf(-1, 1)) c.drawRoundRect(RectF(cx + d * s * 0.36f - s * 0.17f, cy - s * 0.72f, cx + d * s * 0.36f + s * 0.17f, cy + s * 0.72f), s * 0.08f, s * 0.08f, p)
    }

    /** Cartão de música do celular com uma foto sua de capa. */
    fun player(c: Canvas, b: RectF, song: String, who: String, cover: Shot?, accent: Int) {
        val h = b.height(); val r = h * 0.2f
        c.drawRoundRect(b, r, r, paint(-1) { shader = LinearGradient(b.left, b.top, b.right, b.bottom, 0xF26B6663.toInt(), 0xF21E1C1C.toInt(), Shader.TileMode.CLAMP); setShadowLayer(h * 0.08f, 0f, h * 0.04f, 0x73000000) })
        c.drawRoundRect(RectF(b).apply { inset(1.5f, 1.5f) }, r, r, paint(0x59FFFFFF) { style = Paint.Style.STROKE; strokeWidth = 2f })
        val m = h * 0.1f; picture(c, cover, RectF(b.left + m, b.top + m, b.left + h - m, b.bottom - m), r * 0.62f, accent)
        val x = b.left + h + m * 0.6f; val w = b.right - x - m * 2
        val t = paint(-1) { typeface = semi; textSize = h * 0.165f }; c.drawText(cut(song, t, w), x, b.top + h * 0.29f, t)
        val u = paint(0xB3FFFFFF.toInt()) { typeface = semi; textSize = h * 0.135f }; c.drawText(cut(who, u, w), x, b.top + h * 0.47f, u)
        controls(c, x + w / 2, b.top + h * 0.655f, h * 0.13f)
        val y = b.top + h * 0.86f; val line = h * 0.022f
        c.drawRoundRect(RectF(x, y - line, x + w, y + line), line, line, paint(0x59FFFFFF)); c.drawRoundRect(RectF(x, y - line, x + w * 0.42f, y + line), line, line, paint(-1))
    }

    /** A música deitada no chão, em perspectiva. */
    fun floor(c: Canvas, b: RectF, song: String, who: String, cover: Shot?, accent: Int) {
        val w = 600f; val h = 860f
        val m = Matrix().apply { setPolyToPoly(floatArrayOf(0f, 0f, w, 0f, w, h, 0f, h), 0, floatArrayOf(b.left + b.width() * 0.17f, b.top, b.right - b.width() * 0.17f, b.top, b.right, b.bottom, b.left, b.bottom), 0, 4) }
        c.save(); c.concat(m)
        c.drawRoundRect(RectF(0f, 0f, w, h), 46f, 46f, paint(0xD9282625.toInt()))
        picture(c, cover, RectF(36f, 36f, w - 36f, 564f), 22f, accent)
        val t = paint(-1) { typeface = semi; textSize = 40f }; c.drawText(cut(song, t, w - 80), 40f, 630f, t)
        val u = paint(0xB3FFFFFF.toInt()) { typeface = semi; textSize = 34f }; c.drawText(cut(who, u, w - 80), 40f, 676f, u)
        c.drawRoundRect(RectF(40f, 706f, w - 40f, 714f), 4f, 4f, paint(0x59FFFFFF)); c.drawRoundRect(RectF(40f, 706f, 260f, 714f), 4f, 4f, paint(-1))
        controls(c, w / 2, 782f, 58f); c.restore()
    }

    /** Pedaço de mapa inventado, com o nome que você quiser e sua foto no alfinete. */
    fun map(c: Canvas, b: RectF, area: String, street: String, face: Shot?, accent: Int, seed: Long) {
        val r = Random(seed); val rad = b.height() * 0.11f; val clip = Path().apply { addRoundRect(b, rad, rad, Path.Direction.CW) }
        c.drawPath(clip, paint(0xFFE9EAEE.toInt()) { setShadowLayer(24f, 0f, 12f, 0x80000000.toInt()) })
        c.save(); c.clipPath(clip)
        val u = b.height() / 10
        for (i in 0..22) { val x = b.left + r.nextFloat() * b.width(); val y = b.top + r.nextFloat() * b.height(); c.drawRoundRect(RectF(x, y, x + u * (1 + r.nextFloat() * 1.4f), y + u * (0.8f + r.nextFloat())), 4f, 4f, paint(if (i % 6 == 0) 0xFFF2E6D2.toInt() else 0xFFDDDFE5.toInt())) }
        c.drawCircle(b.left + b.width() * 0.06f, b.bottom - u, u * 2.2f, paint(0xFFA9DDA0.toInt()))
        for (pass in 0..1) { val q = Random(seed + 1)
            for (i in 0..8) { val wide = if (i < 3) u * 0.62f else u * 0.3f
                val p = Path().apply { if (i % 2 == 0) { val y = b.top + (q.nextFloat() * 1.2f - 0.1f) * b.height(); moveTo(b.left - 9, y); cubicTo(b.left + b.width() * 0.3f, y + (q.nextFloat() - 0.5f) * u * 4, b.left + b.width() * 0.6f, y + (q.nextFloat() - 0.5f) * u * 5, b.right + 9, y + (q.nextFloat() - 0.5f) * u * 6) }
                    else { val x = b.left + (0.06f + i * 0.11f) * b.width(); moveTo(x, b.top - 9); cubicTo(x + (q.nextFloat() - 0.5f) * u * 3, b.top + b.height() * 0.4f, x + (q.nextFloat() - 0.5f) * u * 4, b.top + b.height() * 0.6f, x + (q.nextFloat() - 0.5f) * u * 5, b.bottom + 9) } }
                c.drawPath(p, paint(if (pass == 0) 0xFFB4B9C6.toInt() else 0xFFFBFBFC.toInt()) { style = Paint.Style.STROKE; strokeWidth = wide + if (pass == 0) 4f else 0f }) } }
        val cx = b.centerX()
        val t = paint(0xFF5A5F6B.toInt()) { typeface = bold; textAlign = Paint.Align.CENTER; letterSpacing = 0.06f; setShadowLayer(5f, 0f, 0f, -1) }; fit(t, area.uppercase(), b.width() * 0.5f, u * 1.15f); c.drawText(area.uppercase(), cx - b.width() * 0.08f, b.centerY(), t)
        val px = b.left + b.width() * 0.68f; val py = b.top + b.height() * 0.36f; val pr = u * 1.55f
        val dot = py + pr * 1.75f
        c.drawPath(Path().apply { moveTo(px - pr * 0.5f, py + pr * 0.8f); lineTo(px, dot - u * 0.3f); lineTo(px + pr * 0.5f, py + pr * 0.8f); close() }, paint(-1))
        c.drawCircle(px, py, pr, paint(-1) { setShadowLayer(8f, 0f, 4f, 0x59000000) }); picture(c, face, RectF(px - pr * 0.86f, py - pr * 0.86f, px + pr * 0.86f, py + pr * 0.86f), pr, accent)
        c.drawCircle(px, dot, u * 0.36f, paint(-1)); c.drawCircle(px, dot, u * 0.26f, paint(0xFF2C7BE5.toInt()))
        val s = paint(0xFF5A5F6B.toInt()) { typeface = semi; textAlign = Paint.Align.CENTER; setShadowLayer(5f, 0f, 0f, -1) }; fit(s, street, b.width() * 0.4f, u * 0.62f); c.drawText(street, px, dot + u * 1.1f, s)
        val bx = b.right - u * 1.15f
        c.drawCircle(bx, b.top + u * 1.9f, u * 0.75f, paint(-1) { setShadowLayer(6f, 0f, 3f, 0x40000000) }); c.drawText("3D", bx, b.top + u * 2.15f, paint(0xFF222222.toInt()) { typeface = bold; textSize = u * 0.68f; textAlign = Paint.Align.CENTER })
        c.drawPath(Path().apply { val y = b.top + u * 4.2f; moveTo(bx - u * 0.5f, y); lineTo(bx + u * 0.5f, y - u * 0.5f); lineTo(bx + u * 0.05f, y + u * 0.55f); lineTo(bx - u * 0.05f, y + u * 0.05f); close() }, paint(0xFF2C7BE5.toInt()))
        c.restore()
    }

    /** Tela de passeio de rua em 360 graus. */
    fun street(c: Canvas, b: RectF, title: String, pin: Boolean) {
        val w = b.width(); val h = b.height()
        val t = paint(-1) { typeface = semi; textAlign = Paint.Align.CENTER; setShadowLayer(8f, 0f, 2f, 0xA6000000.toInt()) }; fit(t, title, w * 0.42f, w * 0.042f); c.drawText(title, b.centerX(), b.top + w * 0.075f, t)
        fun round(x: Float, y: Float, draw: (Paint) -> Unit) { c.drawCircle(x, y, w * 0.032f, paint(0xCC5A5654.toInt())); draw(paint(-1) { strokeWidth = w * 0.005f; style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }) }
        val y = b.top + w * 0.065f; val q = w * 0.012f
        round(b.left + w * 0.06f, y) { p -> c.drawPath(Path().apply { moveTo(b.left + w * 0.065f, y - q); lineTo(b.left + w * 0.054f, y); lineTo(b.left + w * 0.065f, y + q) }, p) }
        round(b.right - w * 0.06f, y) { p -> for (i in -1..1) c.drawPoint(b.right - w * 0.06f + i * q, y, p.apply { strokeWidth = w * 0.008f }) }
        round(b.right - w * 0.145f, y) { p -> val x = b.right - w * 0.145f; c.drawLine(x, y + q * 0.5f, x, y - q * 1.2f, p); c.drawLine(x - q * 0.6f, y - q * 0.6f, x, y - q * 1.2f, p); c.drawLine(x + q * 0.6f, y - q * 0.6f, x, y - q * 1.2f, p); c.drawRect(x - q, y - q * 0.2f, x + q, y + q * 1.2f, p) }
        for (side in listOf(-1, 1)) { val cx = b.centerX() + side * w * 0.25f; val cy = b.bottom - h * 0.14f
            fun at(q: Path, u: Float, v: Float) = if (q.isEmpty) q.moveTo(cx + side * u * w, cy + v * h) else q.lineTo(cx + side * u * w, cy + v * h)
            // seta larga vista de cima, deitada no chão
            val p = Path().apply { at(this, 0.04f, 0.075f); at(this, 0.065f, -0.005f); at(this, -0.10f, -0.03f); at(this, -0.03f, -0.055f); at(this, 0.135f, -0.03f); at(this, 0.115f, 0.075f); close() }
            c.save(); c.translate(w * 0.004f, h * 0.007f); c.drawPath(p, paint(0x99555555.toInt())); c.restore(); c.drawPath(p, paint(0xFFF2F1EF.toInt())) }
        if (pin) pin(c, RectF(b.left + w * 0.68f, b.top + h * 0.6f, b.left + w * 0.75f, b.top + h * 0.6f + w * 0.1f))
    }
    fun pin(c: Canvas, b: RectF) {
        val r = b.width() / 2; val cx = b.centerX(); val cy = b.top + r
        val p = Path().apply { addCircle(cx, cy, r, Path.Direction.CW); op(Path().apply { moveTo(cx - r * 0.86f, cy + r * 0.5f); quadTo(cx - r * 0.1f, cy + r * 1.3f, cx, b.bottom); quadTo(cx + r * 0.1f, cy + r * 1.3f, cx + r * 0.86f, cy + r * 0.5f); close() }, Path.Op.UNION) }
        c.drawPath(p, paint(0xFFEA3A2D.toInt()) { setShadowLayer(r * 0.3f, 0f, r * 0.15f, 0x66000000) }); c.drawCircle(cx, cy, r * 0.36f, paint(0xFF8E1711.toInt()))
    }

    /** Tela da câmera por cima da foto. As linhas de baixo viram um "chão" para os mini eus. */
    fun camera(c: Canvas, b: RectF) {
        val w = b.width(); val h = b.height(); val l = paint(-1) { strokeWidth = w * 0.0035f; setShadowLayer(3f, 0f, 0f, 0x66000000) }
        for (i in 1..2) c.drawLine(b.left + w * i / 3, b.top, b.left + w * i / 3, b.bottom, l)
        c.drawLine(b.left, b.top + h * 0.36f, b.right, b.top + h * 0.36f, l)
        val y = b.top + h * 0.68f; c.drawLine(b.left, y - h * 0.075f, b.left + w * 0.25f, y, l); c.drawLine(b.left + w * 0.25f, y, b.left + w * 0.73f, y, l); c.drawLine(b.left + w * 0.73f, y, b.right, y - h * 0.075f, l)
        val cx = b.centerX(); val by = b.bottom - h * 0.1f
        c.drawCircle(cx, by, w * 0.043f, paint(-1)); c.drawCircle(cx, by, w * 0.05f, paint(0xFF151313.toInt()) { style = Paint.Style.STROKE; strokeWidth = w * 0.007f })
        val pill = RectF(cx - w * 0.11f, b.bottom - h * 0.043f, cx + w * 0.11f, b.bottom - h * 0.012f); c.drawRoundRect(pill, 40f, 40f, paint(0xF2121111.toInt()))
        val t = paint(-1) { typeface = semi; textSize = w * 0.018f; textAlign = Paint.Align.CENTER }; c.drawText("VÍDEO", cx - w * 0.052f, pill.centerY() + w * 0.006f, t); c.drawText("FOTO", cx + w * 0.052f, pill.centerY() + w * 0.006f, t.apply { color = 0xFFFFD21F.toInt() })
        c.drawCircle(cx, by - h * 0.075f, w * 0.022f, paint(0xCC121111.toInt())); c.drawText("1×", cx, by - h * 0.075f + w * 0.006f, t)
        val tr = RectF(b.right - w * 0.24f, b.top + h * 0.04f, b.right - w * 0.05f, b.top + h * 0.085f); c.drawRoundRect(tr, 50f, 50f, paint(0xF2121111.toInt()))
        val q = tr.height() * 0.2f; val ty = tr.centerY()
        c.drawPath(Path().apply { addCircle(tr.left + tr.width() * 0.2f, ty, q, Path.Direction.CW); op(Path().apply { addCircle(tr.left + tr.width() * 0.2f + q * 0.6f, ty - q * 0.4f, q * 0.9f, Path.Direction.CW) }, Path.Op.DIFFERENCE) }, paint(-1))
        c.drawPath(Path().apply { val x = tr.centerX(); moveTo(x + q * 0.3f, ty - q * 1.2f); lineTo(x - q * 0.7f, ty + q * 0.2f); lineTo(x, ty + q * 0.2f); lineTo(x - q * 0.3f, ty + q * 1.2f); lineTo(x + q * 0.7f, ty - q * 0.25f); lineTo(x, ty - q * 0.25f); close() }, paint(0xFFFFD21F.toInt()))
        for (i in -1..1) for (j in -1..1) c.drawCircle(tr.right - tr.width() * 0.2f + i * q * 0.8f, ty + j * q * 0.8f, q * 0.24f, paint(-1))
    }

    /** Coroa de fogo. */
    fun fire(c: Canvas, b: RectF, inner: Int, outer: Int) {
        fun x(v: Float) = b.left + v * b.width()
        fun y(v: Float) = b.top + v * b.height()
        val p = Path().apply {
            moveTo(x(0.03f), y(0.98f))
            // cada língua sobe torta e volta por dentro
            val tips = listOf(floatArrayOf(0.02f, 0.10f, 0.20f, 0.62f), floatArrayOf(0.24f, 0.36f, 0.36f, 0.60f), floatArrayOf(0.44f, 0.0f, 0.56f, 0.55f), floatArrayOf(0.64f, 0.26f, 0.74f, 0.62f), floatArrayOf(0.90f, 0.20f, 0.97f, 0.98f))
            var px = 0.03f; var py = 0.98f
            for ((tx, ty, nx, ny) in tips.map { it.toList() }) {
                cubicTo(x(px - 0.05f), y(py - 0.30f), x(tx + 0.10f), y(ty + 0.42f), x(tx), y(ty))
                cubicTo(x(tx + 0.15f), y(ty + 0.18f), x(nx - 0.05f), y(ny - 0.22f), x(nx), y(ny)); px = nx; py = ny
            }
            quadTo(x(0.5f), y(0.66f), x(0.03f), y(0.98f)); close()
        }
        c.drawPath(p, paint(outer) { style = Paint.Style.STROKE; strokeWidth = b.width() * 0.05f; strokeJoin = Paint.Join.ROUND }); c.drawPath(p, paint(inner))
    }

    fun sparks(c: Canvas, b: RectF, a: Int, d: Int) = listOf(0.1f to 0.0f, 0.4f to 0.36f, 0.1f to 0.72f).forEachIndexed { i, (ox, oy) ->
        c.drawPath(Path().apply { val w = b.width() * 0.14f; val x = b.left + ox * b.width(); val y = b.top + b.height() * (oy + 0.14f); moveTo(x, y); for (j in 1..4) lineTo(x + j * w, y + (if (j % 2 == 1) -1 else 1) * b.height() * 0.07f - j * b.height() * 0.012f) },
            paint(if (i == 1) d else a) { style = Paint.Style.STROKE; strokeWidth = b.width() * 0.055f; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND })
    }

    /** Vidas de videogame. */
    fun hearts(c: Canvas, b: RectF, lives: Float, color: Int) {
        val rows = listOf(".XX.XX.", "XooXooX", "XoooooX", "XoooooX", ".XoooX.", "..XoX..", "...X..."); val s = minOf(b.width() / 23f, b.height() / 7f)
        for (n in 0..2) rows.forEachIndexed { y, row -> row.forEachIndexed { x, ch -> if (ch != '.') {
            val px = b.left + (n * 8 + x) * s; val py = b.top + y * s; val on = n + (x + 0.5f) / 7f < lives
            c.drawRect(px, py, px + s + 0.6f, py + s + 0.6f, paint(if (ch == 'X') 0xFF141212.toInt() else if (on) color else 0xD9FFFFFF.toInt())) } } }
    }

    private fun ink(c: Canvas, p: Path, fill: Int, w: Float) { c.drawPath(p, paint(fill)); c.drawPath(p, paint(0xFF141212.toInt()) { style = Paint.Style.STROKE; strokeWidth = w; strokeJoin = Paint.Join.ROUND; strokeCap = Paint.Cap.ROUND }) }

    /** Diabinho sorridente rabiscado para posar com você. */
    fun monster(c: Canvas, b: RectF, color: Int, flip: Boolean) {
        c.save(); if (flip) c.scale(-1f, 1f, b.centerX(), 0f)
        fun x(v: Float) = b.left + v * b.width()
        fun y(v: Float) = b.top + v * b.height()
        val lw = b.width() * 0.008f
        ink(c, Path().apply { // corpo
            moveTo(x(0.34f), y(0.36f)); cubicTo(x(0.14f), y(0.42f), x(0.10f), y(0.52f), x(0.16f), y(0.60f)); cubicTo(x(0.12f), y(0.70f), x(0.10f), y(0.78f), x(0.05f), y(0.84f)); lineTo(x(0.02f), y(0.90f)); lineTo(x(0.10f), y(0.875f)); lineTo(x(0.12f), y(0.905f)); lineTo(x(0.17f), y(0.85f))
            cubicTo(x(0.20f), y(0.76f), x(0.25f), y(0.70f), x(0.27f), y(0.62f)); cubicTo(x(0.33f), y(0.74f), x(0.32f), y(0.88f), x(0.33f), y(1f)); lineTo(x(0.52f), y(1f)); cubicTo(x(0.53f), y(0.92f), x(0.54f), y(0.86f), x(0.56f), y(0.80f)); cubicTo(x(0.59f), y(0.88f), x(0.61f), y(0.94f), x(0.62f), y(1f)); lineTo(x(0.86f), y(1f))
            cubicTo(x(0.84f), y(0.76f), x(0.92f), y(0.58f), x(0.86f), y(0.42f)); cubicTo(x(0.82f), y(0.36f), x(0.72f), y(0.33f), x(0.60f), y(0.34f)); close()
        }, color, lw)
        ink(c, Path().apply { // cabeça com chifres
            moveTo(x(0.06f), y(0.21f)); cubicTo(x(-0.02f), y(0.13f), x(-0.02f), y(0.06f), x(0.05f), y(0.02f)); cubicTo(x(0.08f), y(0.09f), x(0.14f), y(0.12f), x(0.21f), y(0.125f)); cubicTo(x(0.32f), y(0.095f), x(0.42f), y(0.095f), x(0.50f), y(0.11f)); cubicTo(x(0.52f), y(0.07f), x(0.48f), y(0.03f), x(0.40f), y(0f)); cubicTo(x(0.60f), y(0.0f), x(0.72f), y(0.08f), x(0.74f), y(0.17f))
            cubicTo(x(0.80f), y(0.27f), x(0.74f), y(0.36f), x(0.58f), y(0.40f)); cubicTo(x(0.36f), y(0.44f), x(0.10f), y(0.38f), x(0.06f), y(0.21f)); close()
        }, color, lw)
        val top = Path().apply { moveTo(x(0.14f), y(0.315f)); cubicTo(x(0.34f), y(0.36f), x(0.60f), y(0.33f), x(0.74f), y(0.205f)) }
        val mouth = Path(top).apply { cubicTo(x(0.78f), y(0.30f), x(0.66f), y(0.385f), x(0.50f), y(0.40f)); cubicTo(x(0.32f), y(0.415f), x(0.18f), y(0.38f), x(0.14f), y(0.315f)); close() }
        ink(c, mouth, -1, lw)
        c.save(); c.clipPath(mouth); val z = paint(0xFF141212.toInt()) { style = Paint.Style.STROKE; strokeWidth = lw * 0.75f }
        for (i in 0..13) { val px = 0.12f + i * 0.05f; val yy = 0.42f - (px - 0.1f) * 0.16f; c.drawLine(x(px), y(yy - 0.12f), x(px + 0.026f), y(yy + 0.01f), z); c.drawLine(x(px + 0.026f), y(yy + 0.01f), x(px + 0.05f), y(yy - 0.128f), z) }
        c.restore()
        fun eye(ex: Float, ey: Float, rx: Float, ry: Float) { ink(c, Path().apply { addOval(RectF(x(ex - rx), y(ey - ry), x(ex + rx), y(ey + ry)), Path.Direction.CW) }, -1, lw); val r = b.width() * 0.026f; for (i in 0..3) { val a = i * 0.7854f + 0.2f; c.drawLine(x(ex) - cos(a) * r, y(ey) - sin(a) * r, x(ex) + cos(a) * r, y(ey) + sin(a) * r, paint(0xFF141212.toInt()) { strokeWidth = lw * 0.9f; strokeCap = Paint.Cap.ROUND }) } }
        eye(0.24f, 0.225f, 0.095f, 0.05f); eye(0.50f, 0.185f, 0.135f, 0.062f)
        c.restore()
    }

    /** O braço do diabinho, que passa por cima do seu ombro. */
    fun arm(c: Canvas, b: RectF, color: Int, flip: Boolean) {
        c.save(); if (flip) c.scale(-1f, 1f, b.centerX(), 0f)
        fun x(v: Float) = b.left + v * b.width()
        fun y(v: Float) = b.top + v * b.height()
        // o lado que encosta no corpo fica sem traço
        val p = Path().apply {
            moveTo(x(0f), y(0.60f)); cubicTo(x(0.2f), y(0.46f), x(0.42f), y(0.36f), x(0.60f), y(0.46f)); cubicTo(x(0.55f), y(0.52f), x(0.48f), y(0.62f), x(0.46f), y(0.82f)); lineTo(x(0.58f), y(0.70f)); lineTo(x(0.61f), y(0.96f)); lineTo(x(0.70f), y(0.76f)); lineTo(x(0.78f), y(1f)); lineTo(x(0.84f), y(0.76f)); lineTo(x(0.93f), y(0.99f)); lineTo(x(0.96f), y(0.70f))
            cubicTo(x(1f), y(0.54f), x(1f), y(0.40f), x(0.92f), y(0.24f)); cubicTo(x(0.72f), y(-0.04f), x(0.3f), y(0f), x(0f), y(0.22f))
        }
        ink(c, p, color, b.width() * 0.014f); c.restore()
    }

    fun planet(c: Canvas, b: RectF, color: Int) {
        val s = b.width(); val p = paint(color) { style = Paint.Style.STROKE; strokeWidth = s * 0.028f; strokeCap = Paint.Cap.ROUND }
        c.drawCircle(b.centerX(), b.centerY(), s * 0.3f, p); c.save(); c.rotate(-12f, b.centerX(), b.centerY())
        c.drawArc(RectF(b.left + s * 0.02f, b.centerY() - s * 0.09f, b.right - s * 0.02f, b.centerY() + s * 0.09f), -28f, 236f, false, p); c.restore()
        c.drawPath(star(b.centerX() + s * 0.1f, b.centerY() - s * 0.16f, s * 0.07f, 0f, 4, 0.36f), paint(color))
    }

    /** Escrito com pincel seco. */
    fun brush(c: Canvas, b: RectF, text: String, color: Int) {
        val p = paint(color) { typeface = marker; textAlign = Paint.Align.CENTER; setShadowLayer(10f, 0f, 3f, 0x59000000) }
        fit(p, text, b.width(), b.height() * 1.1f); val m = Rect(); p.getTextBounds(text, 0, text.length, m)
        c.drawText(text, b.centerX(), b.centerY() - m.exactCenterY(), p)
    }
    fun note(c: Canvas, b: RectF, text: String, color: Int) {
        val p = paint(color) { typeface = gochi; textAlign = Paint.Align.CENTER; setShadowLayer(6f, 0f, 2f, if (Colors.luma(color) > 0.5f) 0x73000000 else 0) }
        fit(p, text, b.width(), b.height() * 0.95f); c.drawText(text, b.centerX(), b.centerY() + p.textSize * 0.32f, p)
    }
    fun plain(c: Canvas, b: RectF, text: String, color: Int) {
        val p = paint(color) { typeface = semi; textAlign = Paint.Align.CENTER }
        fit(p, text, b.width(), b.height() * 0.8f); c.drawText(text, b.centerX(), b.centerY() + p.textSize * 0.35f, p)
    }

    /** Diminui a letra até o texto caber na largura. */
    private fun fit(p: Paint, text: String, width: Float, max: Float) {
        p.textSize = max
        val w = p.measureText(text)
        if (w > width) p.textSize = max * width / w
    }
}

enum class Shape { Star, Puzzle, Round }
