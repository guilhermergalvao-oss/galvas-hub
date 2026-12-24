package com.galvas.cam.post

import android.graphics.*
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** Um recorte sem fundo. O bitmap tem só o tamanho do recorte; [box] é o lugar dele na foto original. */
class Piece(val bitmap: Bitmap, val box: Rect) {
    private val marks = HashMap<Int, Bitmap>()
    private var drawing: Bitmap? = null

    /** Folga em volta da silhueta, em fração do lado maior. */
    val pad = 0.09f
    private val side = max(bitmap.width, bitmap.height)
    private val k = min(1f, 460f / side)
    private val sw = max(1, (bitmap.width * k).toInt()); private val sh = max(1, (bitmap.height * k).toInt())
    private val m = (max(sw, sh) * pad).toInt() + 2

    /** Retângulo da silhueta engordada quando o recorte ocupa [r]. */
    fun grown(r: RectF): RectF { val q = r.width() / sw; return RectF(r.left - m * q, r.top - m * q, r.right + m * q, r.bottom + m * q) }

    /** Distância de cada ponto até a silhueta (0 dentro dela). */
    private val field by lazy {
        val small = Bitmap.createScaledBitmap(bitmap, sw, sh, true); val px = IntArray(sw * sh); small.getPixels(px, 0, sw, 0, 0, sw, sh)
        val w = sw + 2 * m; val h = sh + 2 * m
        val d = FloatArray(w * h) { 1e6f }
        for (y in 0 until sh) for (x in 0 until sw) if (px[y * sw + x] ushr 24 > 110) d[(y + m) * w + x + m] = 0f
        for (y in 0 until h) for (x in 0 until w) { val i = y * w + x
            if (x > 0) d[i] = min(d[i], d[i - 1] + 1f); if (y > 0) { d[i] = min(d[i], d[i - w] + 1f); if (x > 0) d[i] = min(d[i], d[i - w - 1] + 1.414f); if (x < w - 1) d[i] = min(d[i], d[i - w + 1] + 1.414f) } }
        for (y in h - 1 downTo 0) for (x in w - 1 downTo 0) { val i = y * w + x
            if (x < w - 1) d[i] = min(d[i], d[i + 1] + 1f); if (y < h - 1) { d[i] = min(d[i], d[i + w] + 1f); if (x < w - 1) d[i] = min(d[i], d[i + w + 1] + 1.414f); if (x > 0) d[i] = min(d[i], d[i + w - 1] + 1.414f) } }
        d
    }

    /** Silhueta branca engordada em [pct]% do lado maior; pinte com um filtro de cor. [rough] = borda de pincel. */
    @Synchronized fun mark(pct: Float, rough: Boolean = false): Bitmap = marks.getOrPut((pct * 100).toInt() * 2 + if (rough) 1 else 0) {
        val w = sw + 2 * m; val h = sh + 2 * m; val r = max(sw, sh) * pct / 100f; val rnd = java.util.Random(7)
        val px = IntArray(w * h) { i ->
            val x = i % w; val y = i / w
            val n = if (rough) (sin(x * 0.55f + sin(y * 0.31f) * 2f) + sin(y * 0.62f + sin(x * 0.27f) * 2f)) * r * 0.05f + (rnd.nextFloat() - 0.5f) * r * 0.22f else 0f
            ((r + n - field[i] + 0.5f).coerceIn(0f, 1f) * 255).toInt() shl 24 or 0xFFFFFF
        }
        Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888)
    }

    /** Versão "desenho": poucas cores chapadas e traço preto nas bordas. */
    @Synchronized fun comic(): Bitmap = drawing ?: run {
        val q = min(1f, 900f / side); val w = max(1, (bitmap.width * q).toInt()); val h = max(1, (bitmap.height * q).toInt())
        val src = Bitmap.createScaledBitmap(bitmap, w, h, true); val px = IntArray(w * h); src.getPixels(px, 0, w, 0, 0, w, h)
        // mediana barata: média que ignora vizinhos muito diferentes, duas vezes, para sumir com textura de tecido
        var cur = px
        repeat(3) { round ->
            val s = if (round == 0) 1 else 2
            val o = IntArray(w * h)
            for (y in 0 until h) for (x in 0 until w) {
                val c = cur[y * w + x]; if (c ushr 24 == 0) { continue }
                var r = 0; var g = 0; var b = 0; var n = 0
                for (dy in -2..2) for (dx in -2..2) {
                    val xx = x + dx * s; val yy = y + dy * s; if (xx !in 0 until w || yy !in 0 until h) continue
                    val p = cur[yy * w + xx]; if (p ushr 24 < 128) continue
                    if (abs((p shr 16 and 255) - (c shr 16 and 255)) + abs((p shr 8 and 255) - (c shr 8 and 255)) + abs((p and 255) - (c and 255)) > 70) continue
                    r += p shr 16 and 255; g += p shr 8 and 255; b += p and 255; n++
                }
                o[y * w + x] = if (n == 0) c else (c and 0xFF000000.toInt()) or (r / n shl 16) or (g / n shl 8) or b / n
            }
            cur = o
        }
        fun lum(i: Int) = ((cur[i] shr 16 and 255) * 77 + (cur[i] shr 8 and 255) * 150 + (cur[i] and 255) * 29) shr 8
        val out = IntArray(w * h); val e = max(1, w / 320)
        for (y in 0 until h) for (x in 0 until w) {
            val i = y * w + x; val a = cur[i] ushr 24; if (a == 0) continue
            val l = lum(i); val steps = 5
            val t = (((l * steps / 256) + 0.55f) / steps * 255f); val g = if (l < 6) 1f else t / l
            fun c(s: Int): Int { val v = cur[i] shr s and 255; val z = l + (v - l) * 1.35f; return (z * g).toInt().coerceIn(0, 255) }
            var edge = 0f
            if (x in e until w - e && y in e until h - e) edge = hypot((lum(i + e) - lum(i - e)).toFloat(), (lum(i + e * w) - lum(i - e * w)).toFloat())
            val ink = 1f - ((edge - 26f) / 22f).coerceIn(0f, 1f) * 0.92f
            out[i] = (a shl 24) or ((c(16) * ink).toInt() shl 16) or ((c(8) * ink).toInt() shl 8) or (c(0) * ink).toInt()
        }
        Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888).also { drawing = it }
    }

    /** Faz antes, fora da tela, a parte pesada dos efeitos. */
    fun prepare(fx: Fx?) { when (fx) { Fx.Comic -> { comic(); mark(1.1f) } Fx.Glow -> { mark(2.2f, true); mark(4.4f, true) } Fx.Slices -> mark(0.8f, true); else -> mark(0.2f) } }

    /** Há recorte neste ponto (0..1 da caixa)? */
    fun solid(u: Float, v: Float) = u in 0f..0.999f && v in 0f..0.999f && bitmap.getPixel((u * bitmap.width).toInt(), (v * bitmap.height).toInt()) ushr 24 > 60

    companion object {
        /** Corta as sobras transparentes de um recorte do tamanho da foto. null se sobrou quase nada. */
        fun of(full: Bitmap, left: Int = 0, top: Int = 0, minShare: Float = 0.01f, total: Int = full.width * full.height): Piece? {
            val w = full.width; val h = full.height; val row = IntArray(w)
            var l = w; var t = h; var r = -1; var bt = -1; var n = 0
            for (y in 0 until h step 2) {
                full.getPixels(row, 0, w, 0, y, w, 1)
                for (x in 0 until w step 2) if (row[x] ushr 24 > 60) { n++; if (x < l) l = x; if (x > r) r = x; if (y < t) t = y; if (y > bt) bt = y }
            }
            if (n * 4 < total * minShare) return null
            val b = Rect(l, t, min(w, r + 2), min(h, bt + 2))
            return Piece(Bitmap.createBitmap(full, b.left, b.top, b.width(), b.height()), b.apply { offset(left, top) })
        }
    }
}

/** Uma peça de roupa solta e o jeito de vestir. */
class Garment(val piece: Piece, val kind: com.galvas.cam.core.Wear, val onto: Long, val worn: com.galvas.cam.core.Body? = null)
