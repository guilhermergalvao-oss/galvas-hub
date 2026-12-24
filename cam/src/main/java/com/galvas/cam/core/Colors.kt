package com.galvas.cam.core

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** Descobre a cor que "manda" nas fotos, para o fundo do post combinar com elas. */
object Colors {
    fun hsv(c: Int): FloatArray {
        val r = (c shr 16 and 255) / 255f; val g = (c shr 8 and 255) / 255f; val b = (c and 255) / 255f
        val mx = max(r, max(g, b)); val mn = min(r, min(g, b)); val d = mx - mn
        val h = when {
            d < 1e-5f -> 0f
            mx == r -> 60f * (((g - b) / d + 6f) % 6f)
            mx == g -> 60f * ((b - r) / d + 2f)
            else -> 60f * ((r - g) / d + 4f)
        }
        return floatArrayOf(h, if (mx <= 0f) 0f else d / mx, mx)
    }

    fun fromHsv(h: Float, s: Float, v: Float): Int {
        val hh = ((h % 360f) + 360f) % 360f / 60f
        val c = v * s; val x = c * (1 - abs(hh % 2 - 1)); val m = v - c
        val (r, g, b) = when (hh.toInt()) {
            0 -> Triple(c, x, 0f); 1 -> Triple(x, c, 0f); 2 -> Triple(0f, c, x)
            3 -> Triple(0f, x, c); 4 -> Triple(x, 0f, c); else -> Triple(c, 0f, x)
        }
        fun i(f: Float) = ((f + m) * 255f + 0.5f).toInt().coerceIn(0, 255)
        return (255 shl 24) or (i(r) shl 16) or (i(g) shl 8) or i(b)
    }

    fun luma(c: Int) = (0.299f * (c shr 16 and 255) + 0.587f * (c shr 8 and 255) + 0.114f * (c and 255)) / 255f

    const val INK = 0xFF141212.toInt()
    const val PAPER = 0xFFF1ECE4.toInt()

    /** Cores sugeridas, da mais forte para a mais fraca. Sempre termina com escuro e claro neutros. */
    fun palette(photos: List<IntArray>): List<Int> {
        val bins = 24
        val score = FloatArray(bins); val hs = FloatArray(bins); val ss = FloatArray(bins); val vs = FloatArray(bins); val ws = FloatArray(bins)
        for (px in photos) {
            val one = FloatArray(bins)
            for (p in px) {
                val (h, s, v) = hsv(p)
                if (s < 0.35f || v < 0.22f) continue
                val skin = h in 8f..42f && s < 0.68f
                val w = s * s * v * (if (skin) 0.12f else 1f)
                // desloca meia faixa para o vermelho (0/360) não ficar dividido em dois
                val hh = (h + 7.5f) % 360f
                val b = (hh / 15f).toInt().coerceIn(0, bins - 1)
                one[b] += w; ws[b] += w; hs[b] += (hh - b * 15f) * w; ss[b] += s * w; vs[b] += v * w
            }
            // raiz: a cor que aparece em várias fotos ganha da que domina uma só
            for (b in 0 until bins) score[b] += kotlin.math.sqrt(one[b] / px.size)
        }
        val picks = ArrayList<Int>()
        val used = ArrayList<Int>()
        for (b in score.indices.sortedByDescending { score[it] }) {
            if (score[b] < 0.05f || picks.size == 3) break
            if (used.any { val d = abs(it - b); min(d, bins - d) < 2 }) continue
            used += b
            val h = b * 15f + hs[b] / ws[b] - 7.5f
            picks += fromHsv(h, (ss[b] / ws[b] * 1.12f).coerceIn(0.55f, 0.95f), (vs[b] / ws[b]).coerceIn(0.55f, 0.82f))
        }
        return picks + listOf(INK, PAPER)
    }

    /** Papel amassado: soma de dobras aleatórias. Devolve luz de 0 (sombra) a 1 (brilho), 0.5 = neutro. */
    fun crumple(w: Int, h: Int, seed: Long, folds: Int = 90): FloatArray {
        val r = java.util.Random(seed)
        val nx = FloatArray(folds); val ny = FloatArray(folds); val d = FloatArray(folds); val a = FloatArray(folds); val reach = FloatArray(folds)
        val cx = FloatArray(folds); val cy = FloatArray(folds)
        for (i in 0 until folds) {
            val t = r.nextFloat() * 6.2832f
            nx[i] = kotlin.math.cos(t); ny[i] = kotlin.math.sin(t)
            cx[i] = r.nextFloat(); cy[i] = r.nextFloat() * h / w
            d[i] = nx[i] * cx[i] + ny[i] * cy[i]
            a[i] = 0.35f + r.nextFloat() * 0.65f
            reach[i] = 0.08f + r.nextFloat() * r.nextFloat() * 0.42f
        }
        val p1 = r.nextFloat() * 6f; val p2 = r.nextFloat() * 6f
        val o = FloatArray(w * h)
        for (y in 0 until h) for (x in 0 until w) {
            val px = x.toFloat() / w; val py = y.toFloat() / w
            // entorta um pouco as linhas: papel de verdade não dobra reto
            val fx = px + 0.020f * kotlin.math.sin(py * 13f + p1) + 0.007f * kotlin.math.sin(py * 37f + px * 21f + p2)
            val fy = py + 0.020f * kotlin.math.sin(px * 11f + p2) + 0.007f * kotlin.math.sin(px * 41f - py * 17f + p1)
            var gx = 0f; var gy = 0f
            for (i in 0 until folds) {
                val q = (fx - cx[i]) * (fx - cx[i]) + (fy - cy[i]) * (fy - cy[i])
                val rr = reach[i] * reach[i]
                if (q > rr) continue
                val fade = 1f - q / rr
                val dist = nx[i] * fx + ny[i] * fy - d[i]
                // perto da dobra o papel vira rápido; longe, a inclinação some
                val s = (dist / 0.006f).coerceIn(-1f, 1f) * a[i] * fade * kotlin.math.exp(-abs(dist) * 16f)
                gx += nx[i] * s; gy += ny[i] * s
            }
            o[y * w + x] = (0.5f + (gx * -0.62f + gy * -0.78f) * 0.15f + (r.nextFloat() - 0.5f) * 0.03f).coerceIn(0f, 1f)
        }
        return o
    }
}
