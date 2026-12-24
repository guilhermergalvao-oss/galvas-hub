package com.galvas.cam.core

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/** Pontos do corpo em pixels da foto. "Esq"/"Dir" é o lado da imagem, não o da pessoa: assim vale de frente e de costas. */
class Body(val x: FloatArray, val y: FloatArray, val ok: BooleanArray) {
    companion object {
        const val HEAD = 0; const val SL = 1; const val SR = 2; const val EL = 3; const val ER = 4; const val WL = 5; const val WR = 6
        const val HL = 7; const val HR = 8; const val KL = 9; const val KR = 10; const val AL = 11; const val AR = 12
        const val N = 13

        /** Sem detector (ou se ele não achou): imagina uma pessoa em pé dentro da caixa do recorte. */
        fun guess(l: Float, t: Float, r: Float, b: Float): Body {
            val w = min(r - l, (b - t) * 0.36f); val cx = (l + r) / 2; val h = b - t
            fun p(dx: Float, dy: Float) = cx + dx * w to t + dy * h
            val pts = listOf(p(0f, .08f), p(-.30f, .19f), p(.30f, .19f), p(-.40f, .34f), p(.40f, .34f), p(-.42f, .48f), p(.42f, .48f), p(-.19f, .50f), p(.19f, .50f), p(-.19f, .72f), p(.19f, .72f), p(-.19f, .94f), p(.19f, .94f))
            return Body(FloatArray(N) { pts[it].first }, FloatArray(N) { pts[it].second }, BooleanArray(N) { true })
        }
    }

    val shoulders get() = max(1f, hypot(x[SR] - x[SL], y[SR] - y[SL]))
    val torso get() = max(1f, hypot((x[HL] + x[HR] - x[SL] - x[SR]) / 2, (y[HL] + y[HR] - y[SL] - y[SR]) / 2))
    /** Dá para vestir: ombros e quadril visíveis. */
    val usable get() = ok[SL] && ok[SR] && ok[HL] && ok[HR]
    fun moved(dx: Float, dy: Float) = Body(FloatArray(N) { x[it] + dx }, FloatArray(N) { y[it] + dy }, ok)
}

/** Escala e posição (sem girar) que melhor encaixam o corpo [a] no corpo [b]: devolve escala, dx, dy. */
fun fitBody(a: Body, b: Body): FloatArray? {
    val i = (0 until Body.N).filter { a.ok[it] && b.ok[it] && it !in listOf(Body.WL, Body.WR, Body.EL, Body.ER) }
    if (i.size < 4) return null
    val ax = i.sumOf { a.x[it].toDouble() } / i.size; val ay = i.sumOf { a.y[it].toDouble() } / i.size
    val bx = i.sumOf { b.x[it].toDouble() } / i.size; val by = i.sumOf { b.y[it].toDouble() } / i.size
    val sa = i.sumOf { (a.x[it] - ax) * (a.x[it] - ax) + (a.y[it] - ay) * (a.y[it] - ay) }
    val sb = i.sumOf { (b.x[it] - bx) * (b.x[it] - bx) + (b.y[it] - by) * (b.y[it] - by) }
    if (sa < 1 || sb < 1) return null
    val s = kotlin.math.sqrt(sb / sa)
    return floatArrayOf(s.toFloat(), (bx - ax * s).toFloat(), (by - ay * s).toFloat())
}

/** Entorta o plano para levar cada ponto p ao ponto q, mantendo o resto natural (mínimos quadrados móveis, versão similaridade). */
class Warp(private val px: FloatArray, private val py: FloatArray, private val qx: FloatArray, private val qy: FloatArray) {
    fun map(x: Float, y: Float, out: FloatArray, at: Int) {
        var sw = 0.0; var pcx = 0.0; var pcy = 0.0; var qcx = 0.0; var qcy = 0.0
        val w = DoubleArray(px.size)
        for (i in px.indices) {
            val d = ((px[i] - x) * (px[i] - x) + (py[i] - y) * (py[i] - y)).toDouble()
            if (d < 1e-4) { out[at] = qx[i]; out[at + 1] = qy[i]; return }
            w[i] = 1.0 / d
            sw += w[i]; pcx += w[i] * px[i]; pcy += w[i] * py[i]; qcx += w[i] * qx[i]; qcy += w[i] * qy[i]
        }
        pcx /= sw; pcy /= sw; qcx /= sw; qcy /= sw
        var mu = 0.0; var a = 0.0; var b = 0.0
        for (i in px.indices) {
            val ux = px[i] - pcx; val uy = py[i] - pcy; val vx = qx[i] - qcx; val vy = qy[i] - qcy
            mu += w[i] * (ux * ux + uy * uy); a += w[i] * (ux * vx + uy * vy); b += w[i] * (ux * vy - uy * vx)
        }
        if (mu < 1e-9) { out[at] = (x - pcx + qcx).toFloat(); out[at + 1] = (y - pcy + qcy).toFloat(); return }
        a /= mu; b /= mu
        val dx = x - pcx; val dy = y - pcy
        out[at] = (a * dx - b * dy + qcx).toFloat(); out[at + 1] = (b * dx + a * dy + qcy).toFloat()
    }

    /** Malha para o Canvas.drawBitmapMesh: (mw+1)*(mh+1) pontos de uma imagem w x h. */
    fun mesh(w: Int, h: Int, mw: Int, mh: Int) = FloatArray((mw + 1) * (mh + 1) * 2).also {
        var k = 0
        for (j in 0..mh) for (i in 0..mw) { map(w * i / mw.toFloat(), h * j / mh.toFloat(), it, k); k += 2 }
    }
}

enum class Wear(val label: String) { Top("Parte de cima"), Pants("Calça"), Shoes("Calçado"), Hat("Boné"), Extra("Acessório") }

/** Descobre onde ficam ombros, barra, cintura… numa peça de roupa sem fundo e liga aos pontos do corpo. */
object Dress {
    /** solid(x, y) diz se há tecido ali. w x h é o tamanho da peça. */
    fun warp(kind: Wear, w: Int, h: Int, body: Body, solid: (Int, Int) -> Boolean): Warp {
        val s = ArrayList<Pair<Float, Float>>(); val d = ArrayList<Pair<Float, Float>>()
        fun tie(sx: Float, sy: Float, dx: Float, dy: Float) { s += sx to sy; d += dx to dy }
        val b = body
        // direção "para baixo" do tronco, para subir/descer pontos acompanhando a inclinação
        val sx = (b.x[Body.SL] + b.x[Body.SR]) / 2; val sy = (b.y[Body.SL] + b.y[Body.SR]) / 2
        val hx = (b.x[Body.HL] + b.x[Body.HR]) / 2; val hy = (b.y[Body.HL] + b.y[Body.HR]) / 2
        val tx = hx - sx; val ty = hy - sy
        fun out(i: Int, cx: Float, cy: Float, k: Float) = cx + (b.x[i] - cx) * k to cy + (b.y[i] - cy) * k
        /** Começo e fim do tecido na linha y; o maior trecho contínuo. */
        fun run(y: Int): Pair<Int, Int>? {
            var best: Pair<Int, Int>? = null; var from = -1; var gap = 0
            val hole = max(2, w / 60)
            for (x in 0..w) {
                val on = x < w && solid(x, y.coerceIn(0, h - 1))
                if (on) { if (from < 0) from = x; gap = 0 } else if (from >= 0 && (++gap > hole || x == w)) {
                    val to = x - gap
                    if (best == null || to - from > best.second - best.first) best = from to to
                    from = -1; gap = 0
                }
            }
            return best
        }
        fun topAt(x: Int): Int { for (y in 0 until h) if (solid(x.coerceIn(0, w - 1), y)) return y; return 0 }
        when (kind) {
            Wear.Top -> {
                val hem = run((h * 0.88f).toInt()) ?: (w / 4 to w * 3 / 4)
                // manga comprida esticada ao lado do corpo não pode entrar na largura da barra
                val bw = (hem.second - hem.first).toFloat()
                val l = hem.first.toFloat(); val r = hem.second.toFloat()
                val a = l + bw * 0.10f; val c = r - bw * 0.10f
                val shL = out(Body.SL, sx, sy, 1.24f); val shR = out(Body.SR, sx, sy, 1.24f)
                // a costura do ombro fica um pouco acima da junta
                tie(a, topAt(a.toInt()) + h * 0.03f, shL.first - tx * 0.09f, shL.second - ty * 0.09f); tie(c, topAt(c.toInt()) + h * 0.03f, shR.first - tx * 0.09f, shR.second - ty * 0.09f)
                val hw = max(b.shoulders * 0.58f, hypot(b.x[Body.HL] - hx, b.y[Body.HL] - hy) * 1.35f)
                val ux = (b.x[Body.SR] - b.x[Body.SL]) / b.shoulders; val uy = (b.y[Body.SR] - b.y[Body.SL]) / b.shoulders
                val cx = hx + tx * 0.06f; val cy = hy + ty * 0.06f
                tie(l, h * 0.92f, cx - ux * hw, cy - uy * hw); tie(r, h * 0.92f, cx + ux * hw, cy + uy * hw)
                // mangas: ponta mais baixa de cada lado, fora do corpo da peça
                for (left in listOf(true, false)) {
                    val lim = if (left) l - bw * 0.06f else r + bw * 0.06f
                    if (if (left) lim < 2 else lim > w - 3) continue
                    var fx = 0; var fy = -1; val xs = if (left) 0..lim.toInt() else lim.toInt() until w
                    for (x in xs step max(1, w / 120)) for (y in h - 1 downTo 0 step 2) if (solid(x, y)) { if (y > fy) { fy = y; fx = x }; break }
                    if (fy < 0) continue
                    val long = fy > h * 0.6f
                    val e = if (left) Body.EL else Body.ER; val wr = if (left) Body.WL else Body.WR
                    if (!b.ok[e]) continue
                    val shoulderX = if (left) a else c
                    if (long && b.ok[wr]) { tie((shoulderX + fx) / 2, h * 0.08f + fy * 0.5f, b.x[e], b.y[e]); tie(fx.toFloat(), fy.toFloat(), b.x[wr], b.y[wr]) }
                    else { val sh = if (left) Body.SL else Body.SR; tie(fx.toFloat(), fy.toFloat(), b.x[sh] + (b.x[e] - b.x[sh]) * 0.85f + (if (left) -1 else 1) * b.shoulders * 0.1f, b.y[sh] + (b.y[e] - b.y[sh]) * 0.85f) }
                }
            }
            Wear.Pants -> {
                val waist = run((h * 0.05f).toInt()) ?: (0 to w)
                val hw = max(b.shoulders * 0.46f, hypot(b.x[Body.HL] - hx, b.y[Body.HL] - hy) * 1.3f)
                val cx = hx - tx * 0.13f; val cy = hy - ty * 0.13f
                tie(waist.first.toFloat(), h * 0.03f, cx - hw, cy); tie(waist.second.toFloat(), h * 0.03f, cx + hw, cy)
                // barra: com duas pernas separadas há dois trechos; juntas, divide no meio
                val y = (h * 0.95f).toInt(); val on = (0 until w).filter { solid(it, y) }
                val mid = (waist.first + waist.second) / 2
                val lx = on.filter { it < mid }.let { if (it.isEmpty()) w * 0.25f else (it.first() + it.last()) / 2f }
                val rx = on.filter { it >= mid }.let { if (it.isEmpty()) w * 0.75f else (it.first() + it.last()) / 2f }
                val legs = b.ok[Body.AL] && b.ok[Body.AR]; val knees = b.ok[Body.KL] && b.ok[Body.KR]
                val short = h < (waist.second - waist.first) * 1.55f // bermuda vai só até o joelho
                val drop = b.torso
                fun foot(k: Int, an: Int, hip: Int) = when {
                    short && knees -> b.x[k] to b.y[k] + drop * 0.1f
                    legs -> b.x[an] to b.y[an]
                    knees -> b.x[k] + (b.x[k] - b.x[hip]) to b.y[k] + (b.y[k] - b.y[hip])
                    else -> b.x[hip] to b.y[hip] + drop * (if (short) 0.9f else 1.7f)
                }
                val fl = foot(Body.KL, Body.AL, Body.HL); val fr = foot(Body.KR, Body.AR, Body.HR)
                tie(lx, h * 0.97f, fl.first, fl.second); tie(rx, h * 0.97f, fr.first, fr.second)
                if (!short && knees && legs) {
                    tie((waist.first + (mid - waist.first) * 0.5f + lx) / 2, h * 0.55f, b.x[Body.KL], b.y[Body.KL])
                    tie((mid + (waist.second - mid) * 0.5f + rx) / 2, h * 0.55f, b.x[Body.KR], b.y[Body.KR])
                }
            }
            Wear.Shoes, Wear.Hat, Wear.Extra -> {
                val cx: Float; val cy: Float; val width: Float
                when (kind) {
                    Wear.Shoes -> {
                        val y = if (b.ok[Body.AL]) (b.y[Body.AL] + b.y[Body.AR]) / 2 else hy + b.torso * 1.75f
                        cx = if (b.ok[Body.AL]) (b.x[Body.AL] + b.x[Body.AR]) / 2 else hx; cy = y + b.torso * 0.04f
                        width = max(b.shoulders * 0.95f, abs(b.x[Body.AR] - b.x[Body.AL]) + b.shoulders * 0.5f)
                    }
                    Wear.Hat -> { cx = b.x[Body.HEAD]; cy = b.y[Body.HEAD] - b.shoulders * 0.36f; width = b.shoulders * 0.62f }
                    else -> { cx = if (b.ok[Body.WL]) b.x[Body.WL] else sx; cy = if (b.ok[Body.WL]) b.y[Body.WL] else sy + ty * 0.3f; width = b.shoulders * 0.22f }
                }
                val hh = width * h / w
                tie(0f, 0f, cx - width / 2, cy - hh / 2); tie(w.toFloat(), 0f, cx + width / 2, cy - hh / 2); tie(w / 2f, h.toFloat(), cx, cy + hh / 2)
            }
        }
        return Warp(FloatArray(s.size) { s[it].first }, FloatArray(s.size) { s[it].second }, FloatArray(d.size) { d[it].first }, FloatArray(d.size) { d[it].second })
    }

    /** Palpite do tipo de peça. box = l, t, r, b em 0..1 da foto do look; [biggest] é a área da maior peça. */
    fun guess(l: Float, t: Float, r: Float, b: Float, w: Int, h: Int, biggest: Float): Wear {
        val area = (r - l) * (b - t); val ar = w.toFloat() / h
        return when {
            b > 0.72f && t > 0.5f && ar > 0.75f && area in biggest * 0.04f..biggest * 0.7f -> Wear.Shoes
            area < biggest * 0.12f -> if (b < 0.3f && ar > 1f) Wear.Hat else Wear.Extra
            t > 0.3f && ar < 1.1f || ar < 0.55f -> Wear.Pants
            else -> Wear.Top
        }
    }
}

/** Separa objetos sobre um fundo liso (foto de look montado) só pela cor. Devolve o número do objeto em cada ponto, 0 = fundo. */
object Split {
    fun flat(px: IntArray, w: Int, h: Int, minArea: Float = 0.002f): Pair<IntArray, Int> {
        // fundo = cor do meio (mediana) da borda
        val edge = (0 until w).flatMap { listOf(px[it], px[(h - 1) * w + it]) } + (0 until h).flatMap { listOf(px[it * w], px[it * w + w - 1]) }
        fun med(s: Int) = edge.map { it shr s and 255 }.sorted()[edge.size / 2]
        val r = med(16); val g = med(8); val b = med(0)
        fun far(p: Int) = abs((p shr 16 and 255) - r) + abs((p shr 8 and 255) - g) + abs((p and 255) - b)
        // fundo bem liso aceita pouca diferença, para não engolir roupa branca sobre fundo claro
        val noise = edge.map { far(it) }.sorted()[edge.size * 8 / 10]; val limit = (noise * 3).coerceIn(12, 40)
        // fundo é o que se alcança a partir da borda: roupa clara por dentro não vira buraco
        val back = BooleanArray(w * h); val q = IntArray(w * h); var n = 0
        fun push(i: Int) { if (!back[i] && far(px[i]) < limit) { back[i] = true; q[n++] = i } }
        for (x in 0 until w) { push(x); push((h - 1) * w + x) }
        for (y in 0 until h) { push(y * w); push(y * w + w - 1) }
        var k = 0
        while (k < n) { val i = q[k++]; val x = i % w; if (x > 0) push(i - 1); if (x < w - 1) push(i + 1); if (i >= w) push(i - w); if (i < w * (h - 1)) push(i + w) }
        val (id, k2) = label(BooleanArray(w * h) { !back[it] }, w, h, minArea)
        return tones(px, id, k2, w, h)
    }

    /** Duas peças encostadas (bota na calça): separa pela cor quando cada cor ocupa um lugar próprio. Estampa e listra não separam. */
    private fun tones(px: IntArray, id: IntArray, count: Int, w: Int, h: Int): Pair<IntArray, Int> {
        var next = count
        for (j in 1..count) {
            val at = id.indices.filter { id[it] == j }; if (at.size < 60) continue
            fun ch(i: Int, s: Int) = px[i] shr s and 255
            // 2 cores: começa pela mais escura e a mais clara do meio do bolo
            val byLight = at.sortedBy { ch(it, 16) + ch(it, 8) + ch(it, 0) }
            var c = listOf(byLight[at.size / 10], byLight[at.size * 9 / 10]).map { i -> floatArrayOf(ch(i, 16).toFloat(), ch(i, 8).toFloat(), ch(i, 0).toFloat()) }
            fun d(i: Int, k: FloatArray) = (ch(i, 16) - k[0]).let { it * it } + (ch(i, 8) - k[1]).let { it * it } + (ch(i, 0) - k[2]).let { it * it }
            repeat(8) { c = at.groupBy { if (d(it, c[0]) <= d(it, c[1])) 0 else 1 }.let { g -> (0..1).map { k -> val l = g[k]; if (l == null) c[k] else floatArrayOf(l.sumOf { ch(it, 16) }.toFloat() / l.size, l.sumOf { ch(it, 8) }.toFloat() / l.size, l.sumOf { ch(it, 0) }.toFloat() / l.size) } } }
            if ((0..2).sumOf { abs(c[0][it] - c[1][it]).toDouble() } < 110) continue
            class Blob(val pts: List<Int>) { val l = pts.minOf { it % w }; val r = pts.maxOf { it % w }; val t = pts.first() / w; val b = pts.last() / w }
            val blobs = (0..1).mapNotNull { k ->
                val on = BooleanArray(w * h); at.forEach { on[it] = (d(it, c[0]) <= d(it, c[1])) == (k == 0) }
                val (lab, n) = label(on, w, h, 0f); if (n == 0) return@mapNotNull null
                // a mesma cor em vários lugares é listra ou estampa, não outra peça
                val big = lab.toList().groupingBy { it }.eachCount().filterKeys { it > 0 }.maxBy { it.value }.key
                val pts = lab.indices.filter { lab[it] == big }; if (pts.size < on.count { it } * 0.8f) return@mapNotNull null
                Blob(pts)
            }
            if (blobs.size < 2 || blobs.any { it.pts.size < at.size * 0.08f }) continue
            val small = blobs.minBy { it.pts.size }; val large = blobs.maxBy { it.pts.size }
            val common = max(0, min(small.r, large.r) - max(small.l, large.l)) * max(0, min(small.b, large.b) - max(small.t, large.t)).toFloat()
            if (common > 0.55f * (small.r - small.l) * (small.b - small.t)) continue
            // o resto (costura, sola, sombra) vai com o bloco mais perto
            next++; val own = IntArray(w * h); val q = IntArray(at.size); var n = 0; var k = 0
            large.pts.forEach { own[it] = j; q[n++] = it }; small.pts.forEach { own[it] = next; q[n++] = it }
            while (k < n) { val i = q[k++]; val x = i % w
                fun go(o: Int) { if (id[o] == j && own[o] == 0) { own[o] = own[i]; q[n++] = o } }
                if (x > 0) go(i - 1); if (x < w - 1) go(i + 1); if (i >= w) go(i - w); if (i < w * (h - 1)) go(i + w) }
            at.forEach { if (own[it] != 0) id[it] = own[it] }
        }
        return id to next
    }

    fun label(on: BooleanArray, w: Int, h: Int, minArea: Float): Pair<IntArray, Int> {
        val id = IntArray(w * h); val q = IntArray(w * h); var next = 0
        for (s in id.indices) if (on[s] && id[s] == 0) {
            next++; var n = 0; var k = 0; q[n++] = s; id[s] = next
            while (k < n) {
                val i = q[k++]; val x = i % w
                fun go(j: Int) { if (on[j] && id[j] == 0) { id[j] = next; q[n++] = j } }
                if (x > 0) go(i - 1); if (x < w - 1) go(i + 1); if (i >= w) go(i - w); if (i < w * (h - 1)) go(i + w)
            }
            if (n < minArea * w * h) { for (j in 0 until n) { id[q[j]] = 0; on[q[j]] = false }; next-- }
        }
        return id to next
    }

    /** Linha de cima a baixo entre x0 e x1 que passa pelo menor pedaço de gente: separa duas pessoas encostadas. */
    fun seam(alpha: (Int, Int) -> Int, w: Int, h: Int, x0: Int, x1: Int): IntArray {
        val l = min(x0, x1).coerceIn(0, w - 1); val r = max(x0, x1).coerceIn(l, w - 1); val n = r - l + 1; val mid = n / 2f
        val cost = Array(h) { FloatArray(n) }; val from = Array(h) { ByteArray(n) }
        for (y in 0 until h) for (x in 0 until n) {
            var best = Float.MAX_VALUE; var bd = 0
            if (y == 0) best = 0f else for (d in -1..1) if (x + d in 0 until n && cost[y - 1][x + d] < best) { best = cost[y - 1][x + d]; bd = d }
            cost[y][x] = best + alpha(l + x, y) / 255f + 0.15f * abs(x - mid) / max(1f, mid); from[y][x] = bd.toByte()
        }
        val out = IntArray(h); var x = cost[h - 1].indices.minBy { cost[h - 1][it] }
        for (y in h - 1 downTo 0) { out[y] = l + x; x += from[y][x] }
        return out
    }
}
