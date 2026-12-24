package com.galvas.cam.core

import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/**
 * Turbo: melhora a foto só com edição, sem IA. Nada é inventado na imagem.
 * Limpa o granulado, corrige a cor da luz, abre as sombras, dá contraste e nitidez.
 *
 * Também não usa nada do Android (testável no computador).
 */
class Recipe(
    val black: Float, val white: Float, val gamma: Float,
    val gainR: Float, val gainG: Float, val gainB: Float,
    val noise: Float,
    /** Mapa pequeno e borrado da luz, para clarear só onde está escuro. */
    val map: FloatArray, val mapW: Int, val mapH: Int,
)

object Enhance {
    private fun luma(p: Int) = (0.299f * (p shr 16 and 255) + 0.587f * (p shr 8 and 255) + 0.114f * (p and 255)) / 255f

    /** Olha uma miniatura e decide quanto corrigir. [crop] é um pedaço em tamanho real, para medir o granulado. */
    fun analyze(small: IntArray, w: Int, h: Int, crop: IntArray, cw: Int, ch: Int): Recipe {
        val hist = IntArray(256)
        var sum = 0.0
        val lum = FloatArray(small.size)
        for (i in small.indices) { val l = luma(small[i]); lum[i] = l; sum += l; hist[(l * 255).toInt().coerceIn(0, 255)]++ }
        fun pct(p: Float): Float {
            var c = 0; val t = small.size * p
            for (i in 0..255) { c += hist[i]; if (c >= t) return i / 255f }
            return 1f
        }
        val grain = noise(crop, cw, ch)
        // foto muito granulada: puxa menos a luz, porque clarear também clareia o granulado
        val calm = (1f - (grain - 0.012f) * 14f).coerceIn(0.35f, 1f)
        val black = min(pct(0.004f), 0.12f) * 0.85f * calm
        val white = max(pct(0.995f), 0.62f).let { 1f - (1f - it) * 0.85f * calm }
        val mean = (((sum / small.size).toFloat() - black) / (white - black)).coerceIn(0.03f, 0.95f)
        // aproxima o brilho médio de um valor agradável, sem exagero (foto noturna continua noturna)
        val gamma = (ln(0.44f) / ln(mean)).coerceIn(0.62f, 1.12f).let { 1f + (it - 1f) * 0.6f * calm }

        // cor da luz: só os pontos quase cinza contam, senão uma roupa vermelha estragaria a conta
        var r = 0.0; var g = 0.0; var b = 0.0; var n = 0
        for (p in small) {
            val pr = p shr 16 and 255; val pg = p shr 8 and 255; val pb = p and 255
            val mx = max(pr, max(pg, pb)); val mn = min(pr, min(pg, pb))
            if (mx in 50..245 && (mx - mn) < mx * 0.32f) { r += pr; g += pg; b += pb; n++ }
        }
        var gr = 1f; var gg = 1f; var gb = 1f
        if (n > small.size / 12) {
            val m = (r + g + b) / 3
            fun gain(c: Double) = (1f + ((m / c).toFloat() - 1f) * 0.55f).coerceIn(0.88f, 1.14f)
            gr = gain(r); gg = gain(g); gb = gain(b)
        }

        val mw = 48; val mh = max(1, mw * h / w)
        val map = FloatArray(mw * mh); val cnt = IntArray(mw * mh)
        for (y in 0 until h) for (x in 0 until w) {
            val k = min(mh - 1, y * mh / h) * mw + min(mw - 1, x * mw / w)
            map[k] += lum[y * w + x]; cnt[k]++
        }
        for (i in map.indices) if (cnt[i] > 0) map[i] /= cnt[i]
        return Recipe(black, white, gamma, gr, gg, gb, grain, Guide.blur(Guide.blur(map, mw, mh, 2), mw, mh, 2), mw, mh)
    }

    /** Mede o granulado: olha as áreas mais lisas e vê o quanto elas "tremem". */
    fun noise(px: IntArray, w: Int, h: Int): Float {
        val b = 8
        val vals = ArrayList<Float>()
        var y = 1
        while (y + b < h - 1) {
            var x = 1
            while (x + b < w - 1) {
                var s = 0f
                for (yy in y until y + b) for (xx in x until x + b) {
                    val i = yy * w + xx
                    // máscara que ignora degradês e bordas retas
                    s += abs(
                        luma(px[i - w - 1]) + luma(px[i - w + 1]) + luma(px[i + w - 1]) + luma(px[i + w + 1]) -
                            2 * (luma(px[i - 1]) + luma(px[i + 1]) + luma(px[i - w]) + luma(px[i + w])) + 4 * luma(px[i]),
                    )
                }
                vals += s / (b * b) * 1.2533f / 6f
                x += b
            }
            y += b
        }
        if (vals.isEmpty()) return 0.01f
        vals.sort()
        return vals[vals.size / 4].coerceIn(0.002f, 0.09f)
    }

    // vizinhos usados para limpar o granulado (o anel de fora dobra de tamanho em foto muito granulada)
    private val DX = intArrayOf(-1, 0, 1, -1, 1, -1, 0, 1, -2, 2, 0, 0, -2, 2, -2, 2, -3, 3, 0, 0)
    private val DY = intArrayOf(-1, -1, -1, 0, 0, 1, 1, 1, 0, 0, -2, 2, -2, -2, 2, 2, 0, 0, -3, 3)
    const val HALO = 6

    /**
     * Processa uma faixa da imagem.
     * [src] traz as linhas de srcTop até srcTop+srcRows (com sobra de HALO linhas quando existirem).
     * Escreve as linhas [y0, y1) em [out].
     */
    fun strip(
        src: IntArray, srcTop: Int, srcRows: Int, w: Int, fullH: Int,
        y0: Int, y1: Int, out: IntArray, c: Recipe, strength: Float,
    ) {
        val k = strength.coerceIn(0f, 1.5f)
        val lut = FloatArray(1025) { i ->
            val x = ((i / 1024f - c.black * k) / (1f - (c.black + 1f - c.white) * k)).coerceIn(0f, 1f)
            val g = x.pow(1f + (c.gamma - 1f) * k)
            // curva em S leve para dar contraste
            val s = g * g * (3 - 2 * g)
            g + (s - g) * 0.22f * k
        }
        val thr = c.noise * (1.2f + 1.8f * k)
        val clean = min(1f, k * (c.noise / 0.012f)).coerceIn(0f, 1f)
        val sharp = 1.15f * k * (1f - min(0.75f, c.noise * 14f))
        val taps = if (c.noise < 0.005f) 8 else DX.size // foto já limpa: menos conta, mais rápido
        val far = if (c.noise > 0.018f) 2 else 1
        val core = c.noise * 0.9f
        val wr = 1f + (c.gainR - 1f) * k; val wg = 1f + (c.gainG - 1f) * k; val wb = 1f + (c.gainB - 1f) * k

        for (y in y0 until y1) {
            val sy = y - srcTop
            val my = ((y + 0.5f) / fullH * c.mapH - 0.5f).coerceIn(0f, c.mapH - 1f)
            val m0 = my.toInt(); val m1 = min(c.mapH - 1, m0 + 1); val fy = my - m0
            for (x in 0 until w) {
                val p = src[sy * w + x]
                val r0 = (p shr 16 and 255) / 255f; val g0 = (p shr 8 and 255) / 255f; val b0 = (p and 255) / 255f
                val l0 = 0.299f * r0 + 0.587f * g0 + 0.114f * b0

                // média só dos vizinhos parecidos: limpa o liso e preserva a borda
                var sr = r0; var sg = g0; var sb = b0; var n = 1f
                var near = 0f; var ref = l0
                for (j in 0 until taps) {
                    val f = if (j < 8) 1 else far
                    // depois do anel de dentro, compara com a média dele: um ponto de granulado não engana a conta
                    if (j == 8) { val m = near / 8f; if (abs(m - l0) < thr) ref = (l0 + 2 * m) / 3f }
                    val xx = (x + DX[j] * f).coerceIn(0, w - 1); val yy = (sy + DY[j] * f).coerceIn(0, srcRows - 1)
                    val q = src[yy * w + xx]
                    val qr = (q shr 16 and 255) / 255f; val qg = (q shr 8 and 255) / 255f; val qb = (q and 255) / 255f
                    val ql = 0.299f * qr + 0.587f * qg + 0.114f * qb
                    if (j < 8) near += ql
                    val d = abs(ql - ref)
                    if (d < thr) { val wt = 1f - d / thr * 0.6f; sr += qr * wt; sg += qg * wt; sb += qb * wt; n += wt }
                }
                sr /= n; sg /= n; sb /= n
                val sl = 0.299f * sr + 0.587f * sg + 0.114f * sb
                val l = l0 + (sl - l0) * clean * 0.95f
                // o granulado colorido incomoda mais que o de luz: a cor é limpa por inteiro
                var cr = (r0 - l0) + ((sr - sl) - (r0 - l0)) * clean
                var cb = (b0 - l0) + ((sb - sl) - (b0 - l0)) * clean
                var cg = (g0 - l0) + ((sg - sl) - (g0 - l0)) * clean

                // nitidez: reforça o detalhe, mas não o granulado
                var d = l0 - near / 8f
                d = if (d > core) d - core else if (d < -core) d + core else 0f
                val sharpL = (d * sharp).coerceIn(-0.07f, 0.07f)

                // sombra clareada conforme a luz da região
                val mx = ((x + 0.5f) / w * c.mapW - 0.5f).coerceIn(0f, c.mapW - 1f)
                val n0 = mx.toInt(); val n1 = min(c.mapW - 1, n0 + 1); val fx = mx - n0
                val a = c.map[m0 * c.mapW + n0] * (1 - fx) + c.map[m0 * c.mapW + n1] * fx
                val b = c.map[m1 * c.mapW + n0] * (1 - fx) + c.map[m1 * c.mapW + n1] * fx
                val base = (a + (b - a) * fy) * 0.55f + l * 0.45f
                val lift = if (base < 0.45f) 1f + k * (if (far == 2) 0.3f else 0.55f) * ((0.45f - base) / 0.45f).let { it * it } * min(1f, l * 12f)
                else if (base > 0.72f) 1f - k * 0.10f * (base - 0.72f) / 0.28f else 1f

                val li = ((l + sharpL) * lift).coerceIn(0f, 1f) * 1024f
                val i0 = li.toInt().coerceAtMost(1023)
                val lo = lut[i0] + (lut[i0 + 1] - lut[i0]) * (li - i0)

                // cor: acompanha o ganho de luz e ganha vida onde está apagada; pele é poupada
                val gain = (lo / max(l, 0.02f)).coerceIn(0.4f, 2.4f)
                val rr = l + cr; val gg = l + cg; val bb = l + cb
                val hi = max(rr, max(gg, bb)); val low = min(rr, min(gg, bb))
                val sat = if (hi > 0.02f) (hi - low) / hi else 0f
                val skin = rr > gg && gg > bb && sat in 0.15f..0.62f
                val vib = 1f + k * (if (skin) 0.05f else 0.24f) * (1f - sat).coerceIn(0f, 1f)
                val cgain = (0.35f + 0.65f * gain) * vib
                cr *= cgain; cg *= cgain; cb *= cgain

                val or = (((lo + cr) * wr).coerceIn(0f, 1f) * 255f + 0.5f).toInt()
                val og = (((lo + cg) * wg).coerceIn(0f, 1f) * 255f + 0.5f).toInt()
                val ob = (((lo + cb) * wb).coerceIn(0f, 1f) * 255f + 0.5f).toInt()
                out[(y - y0) * w + x] = (255 shl 24) or (or shl 16) or (og shl 8) or ob
            }
        }
    }
}
