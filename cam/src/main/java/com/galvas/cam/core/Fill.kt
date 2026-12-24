package com.galvas.cam.core

import kotlin.math.max
import kotlin.math.min

/**
 * Apaga uma área da imagem e completa copiando pedaços parecidos do resto dela (PatchMatch). Sem IA.
 * Vai do bem pequeno para o maior, e no fim diz de onde copiar cada ponto; assim a cópia final usa a foto em resolução cheia.
 */
object Fill {
    fun mix(a: Int, b: Int, t: Float): Int { fun c(s: Int) = ((a shr s and 255) * (1 - t) + (b shr s and 255) * t + 0.5f).toInt() shl s
        return (0xFF shl 24) or c(16) or c(8) or c(0) }

    /** Continua as cores da volta para dentro do buraco, bem suave (média em pirâmide). */
    fun soft(px: IntArray, w: Int, h: Int, hole: BooleanArray): IntArray {
        class L(val w: Int, val h: Int) { val c = Array(3) { FloatArray(w * h) }; val n = FloatArray(w * h) }
        val top = L(w, h); for (i in px.indices) if (!hole[i]) { top.n[i] = 1f; for (k in 0..2) top.c[k][i] = (px[i] shr (16 - 8 * k) and 255).toFloat() }
        val all = arrayListOf(top)
        while (all.last().let { it.w > 1 || it.h > 1 }) { val a = all.last(); val b = L((a.w + 1) / 2, (a.h + 1) / 2)
            for (y in 0 until a.h) for (x in 0 until a.w) { val i = y * a.w + x; val j = y / 2 * b.w + x / 2; b.n[j] += a.n[i]; for (k in 0..2) b.c[k][j] += a.c[k][i] * a.n[i] }
            for (j in b.n.indices) if (b.n[j] > 0) { for (k in 0..2) b.c[k][j] /= b.n[j]; b.n[j] = minOf(1f, b.n[j]) }
            all += b }
        for (q in all.size - 2 downTo 0) { val a = all[q]; val b = all[q + 1]
            for (y in 0 until a.h) for (x in 0 until a.w) { val i = y * a.w + x; if (a.n[i] > 0) continue
                val fx = ((x - 0.5f) / 2).coerceIn(0f, b.w - 1f); val fy = ((y - 0.5f) / 2).coerceIn(0f, b.h - 1f); val x0 = fx.toInt(); val y0 = fy.toInt(); val x1 = minOf(b.w - 1, x0 + 1); val y1 = minOf(b.h - 1, y0 + 1); val u = fx - x0; val v = fy - y0
                for (k in 0..2) { val c = b.c[k]; a.c[k][i] = (c[y0 * b.w + x0] * (1 - u) + c[y0 * b.w + x1] * u) * (1 - v) + (c[y1 * b.w + x0] * (1 - u) + c[y1 * b.w + x1] * u) * v } } }
        // alisa os degraus que a pirâmide deixa
        repeat(24) { for (k in 0..2) { val c = top.c[k]; for (y in 0 until h) for (x in 0 until w) { val i = y * w + x; if (hole[i]) c[i] = (c[y * w + maxOf(0, x - 1)] + c[y * w + minOf(w - 1, x + 1)] + c[maxOf(0, y - 1) * w + x] + c[minOf(h - 1, y + 1) * w + x]) / 4 } } }
        return IntArray(w * h) { i -> if (hole[i]) (0xFF shl 24) or (top.c[0][i].toInt() shl 16) or (top.c[1][i].toInt() shl 8) or top.c[2][i].toInt() else px[i] }
    }

    private const val R = 3 // pedaços de 7x7

    /** [ban]: lugares de onde não se pode copiar (outras pessoas). Para cada ponto da área, índice do ponto de onde copiar; fora dela, ele mesmo. */
    fun solve(px: IntArray, w: Int, h: Int, hole: BooleanArray, ban: BooleanArray? = null, seed: Long = 1): IntArray {
        val rnd = java.util.Random(seed)
        // pirâmide de tamanhos
        class Lv(val w: Int, val h: Int, val c: Array<FloatArray>, val hole: BooleanArray, val ban: BooleanArray)
        fun level(k: Float): Lv {
            val lw = max(12, (w / k).toInt()); val lh = max(12, (h / k).toInt())
            val c = Array(3) { FloatArray(lw * lh) }; val m = BooleanArray(lw * lh); val no = BooleanArray(lw * lh)
            for (y in 0 until lh) for (x in 0 until lw) {
                val x0 = x * w / lw; val x1 = max(x0 + 1, (x + 1) * w / lw); val y0 = y * h / lh; val y1 = max(y0 + 1, (y + 1) * h / lh)
                var n = 0; var r = 0f; var g = 0f; var b = 0f; var any = false
                for (yy in y0 until min(h, y1)) for (xx in x0 until min(w, x1)) { val i = yy * w + xx; if (ban != null && ban[i]) no[y * lw + x] = true; if (hole[i]) any = true else { n++; r += px[i] shr 16 and 255; g += px[i] shr 8 and 255; b += px[i] and 255 } }
                val i = y * lw + x; m[i] = any
                if (n > 0) { c[0][i] = r / n; c[1][i] = g / n; c[2][i] = b / n }
            }
            return Lv(lw, lh, c, m, no)
        }
        val ks = ArrayList<Float>(); var k = 1f
        while (min(w, h) / k >= 24) { ks += k; k *= 1.7f }
        if (ks.isEmpty()) ks += 1f
        var nn: IntArray? = null; var prev: Lv? = null
        for (kk in ks.reversed()) {
            val v = level(kk); val lw = v.w; val lh = v.h
            // origem válida: pedaço inteiro fora da área
            val near = BooleanArray(lw * lh)
            for (i in v.hole.indices) if (v.hole[i] || v.ban[i]) for (dy in -R..R) for (dx in -R..R) { val x = i % lw + dx; val y = i / lw + dy; if (x in 0 until lw && y in 0 until lh) near[y * lw + x] = true }
            fun legal(x: Int, y: Int) = x in R until lw - R && y in R until lh - R && !near[y * lw + x]
            val src = (0 until lw * lh).filter { legal(it % lw, it / lw) }
            val cells = (0 until lw * lh).filter { v.hole[it] }
            val f = IntArray(lw * lh) { it }
            // começo: um ponto da mesma linha, ou da linha mais próxima que tiver algum
            val rows = src.groupBy { it / lw }; val ys = rows.keys.sorted()
            fun first(i: Int): Int { val y = i / lw; val l = rows[y] ?: rows.getValue(ys.minBy { kotlin.math.abs(it - y) }); return l[rnd.nextInt(l.size)] }
            if (src.isEmpty()) { nn = f; prev = v; continue }
            val p = prev; val old = nn
            if (p != null && old != null) {
                for (i in cells) {
                    val x = i % lw; val y = i / lw; val q = old[min(p.h - 1, y * p.h / lh) * p.w + min(p.w - 1, x * p.w / lw)]
                    val sx = q % p.w * lw / p.w + (x - x / max(1, lw / p.w) * max(1, lw / p.w)); val sy = q / p.w * lh / p.h
                    f[i] = if (legal(sx, sy)) sy * lw + sx else src[rnd.nextInt(src.size)]
                }
                for (i in cells) for (c in 0..2) v.c[c][i] = v.c[c][f[i]]
            } else { smooth(v.c, v.hole, lw, lh); for (i in cells) f[i] = first(i) }
            fun dist(ax: Int, ay: Int, bx: Int, by: Int, lim: Float): Float {
                var d = 0f; var n = 0
                for (dy in -R..R) {
                    val yy = ay + dy; if (yy !in 0 until lh) continue
                    for (dx in -R..R) {
                        val xx = ax + dx; if (xx !in 0 until lw) continue
                        val a = yy * lw + xx; if (v.ban[a]) continue // vizinho é outra pessoa: não serve de comparação
                        val b = (by + dy) * lw + bx + dx; n++
                        // o que é foto de verdade pesa mais do que o que já foi inventado
                        val q = if (v.hole[a]) 1f else 3f
                        for (c in 0..2) { val e = v.c[c][a] - v.c[c][b]; d += e * e * q }
                    }
                    if (d > lim * 49) return Float.MAX_VALUE
                }
                // prefere copiar da mesma altura: chão continua chão, parede continua parede
                val vy = (by - ay).toFloat() / lh; val vx = (bx - ax).toFloat() / lw
                return (if (n == 0) 0f else d / n) + vy * vy * 26000f + vx * vx * 1500f
            }
            val cost = FloatArray(lw * lh)
            repeat(if (lw < 90) 8 else 4) { round ->
                for (i in cells) cost[i] = dist(i % lw, i / lw, f[i] % lw, f[i] / lw, Float.MAX_VALUE / 100)
                repeat(2) { pass ->
                    val step = if (pass % 2 == 0) 1 else -1
                    for (i in if (step > 0) cells else cells.asReversed()) {
                        val x = i % lw; val y = i / lw
                        fun tryAt(sx: Int, sy: Int) { if (legal(sx, sy)) { val d = dist(x, y, sx, sy, cost[i]); if (d < cost[i]) { cost[i] = d; f[i] = sy * lw + sx } } }
                        if (x - step in 0 until lw && v.hole[i - step]) tryAt(f[i - step] % lw + step, f[i - step] / lw)
                        if (y - step in 0 until lh && v.hole[i - step * lw]) tryAt(f[i - step * lw] % lw, f[i - step * lw] / lw + step)
                        var rad = max(lw, lh)
                        while (rad > 1) { tryAt(f[i] % lw + rnd.nextInt(2 * rad + 1) - rad, f[i] / lw + rnd.nextInt(2 * rad + 1) - rad); rad /= 2 }
                    }
                }
                // cada ponto vira a média do que os pedaços vizinhos dizem que ele é
                val nc = Array(3) { FloatArray(cells.size) }
                cells.forEachIndexed { j, i ->
                    val x = i % lw; val y = i / lw; var ws = 0f; var a = 0f; var b = 0f; var g = 0f
                    val rr = if (round < 5 && lw < 90) R else 1
                    for (dy in -rr..rr) for (dx in -rr..rr) {
                        val xx = x + dx; val yy = y + dy; if (xx !in 0 until lw || yy !in 0 until lh) continue
                        val o = yy * lw + xx; if (!v.hole[o]) continue
                        val s = (f[o] / lw - dy).coerceIn(0, lh - 1) * lw + (f[o] % lw - dx).coerceIn(0, lw - 1)
                        val q = 1f / (1f + cost[o]); ws += q; a += v.c[0][s] * q; b += v.c[1][s] * q; g += v.c[2][s] * q
                    }
                    nc[0][j] = a / ws; nc[1][j] = b / ws; nc[2][j] = g / ws
                }
                cells.forEachIndexed { j, i -> for (c in 0..2) v.c[c][i] = nc[c][j] }
            }
            nn = f; prev = v
        }
        return nn!!
    }

    /** Preenchimento liso só para começar. */
    private fun smooth(c: Array<FloatArray>, hole: BooleanArray, w: Int, h: Int) {
        val done = BooleanArray(w * h) { !hole[it] }
        var left = hole.count { it }
        while (left > 0) {
            val add = ArrayList<Int>()
            for (i in hole.indices) if (!done[i]) {
                val x = i % w; val y = i / w; var n = 0; val s = FloatArray(3)
                for ((dx, dy) in listOf(1 to 0, -1 to 0, 0 to 1, 0 to -1)) if (x + dx in 0 until w && y + dy in 0 until h && done[i + dy * w + dx]) { n++; for (q in 0..2) s[q] += c[q][i + dy * w + dx] }
                if (n > 0) { for (q in 0..2) c[q][i] = s[q] / n; add += i }
            }
            if (add.isEmpty()) return
            add.forEach { done[it] = true }; left -= add.size
        }
    }

    /** Copia em resolução cheia. [big] é a foto grande; [map] veio do solve na versão pequena w x h. */
    fun apply(big: IntArray, bw: Int, bh: Int, map: IntArray, w: Int, h: Int, cover: (Int) -> Int): IntArray {
        val out = big.copyOf()
        for (y in 0 until bh) for (x in 0 until bw) {
            val i = y * bw + x; val a = cover(i); if (a <= 0) continue
            // mistura as cópias dos 4 vizinhos para a emenda não aparecer
            val fx = (x + 0.5f) * w / bw - 0.5f; val fy = (y + 0.5f) * h / bh - 0.5f
            val x0 = kotlin.math.floor(fx).toInt(); val y0 = kotlin.math.floor(fy).toInt()
            var r = 0f; var g = 0f; var b = 0f; var ws = 0f
            for (dy in 0..1) for (dx in 0..1) {
                val cx = (x0 + dx).coerceIn(0, w - 1); val cy = (y0 + dy).coerceIn(0, h - 1)
                val q = (1 - kotlin.math.abs(fx - (x0 + dx))) * (1 - kotlin.math.abs(fy - (y0 + dy))); if (q <= 0) continue
                val s = map[cy * w + cx]
                val sx = (x + (s % w - cx) * bw / w).coerceIn(0, bw - 1); val sy = (y + (s / w - cy) * bh / h).coerceIn(0, bh - 1)
                val p = big[sy * bw + sx]; ws += q; r += (p shr 16 and 255) * q; g += (p shr 8 and 255) * q; b += (p and 255) * q
            }
            val t = a / 255f; val o = big[i]
            fun m(n: Float, c: Int) = (n / ws * t + c * (1 - t)).toInt().coerceIn(0, 255)
            out[i] = (255 shl 24) or (m(r, o shr 16 and 255) shl 16) or (m(g, o shr 8 and 255) shl 8) or m(b, o and 255)
        }
        return out
    }
}
