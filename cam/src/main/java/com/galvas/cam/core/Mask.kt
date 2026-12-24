package com.galvas.cam.core

import kotlin.math.sqrt

/** Confere e limpa a máscara (0..255 por ponto) que vem do recorte. */
object Mask {
    /** Quanto a máscara troca de "é" para "não é" em relação ao tamanho. Silhueta limpa fica perto de 4 a 12; recorte picotado passa de 100. */
    fun rough(a: IntArray, w: Int, h: Int): Float {
        var flips = 0; var area = 0
        for (y in 0 until h) for (x in 0 until w) {
            val i = y * w + x; val on = a[i] > 127; if (on) area++
            if (x > 0 && on != a[i - 1] > 127) flips++
            if (y > 0 && on != a[i - w] > 127) flips++
        }
        return if (area == 0) 0f else flips / sqrt(area.toFloat())
    }
    fun good(a: IntArray, w: Int, h: Int) = a.count { it > 127 } > w * h * 0.01f && rough(a, w, h) < 34f

    /** Apaga pedacinhos soltos, bem menores que o maior. */
    fun tidy(a: IntArray, w: Int, h: Int) {
        val s = maxOf(1, maxOf(w, h) / 320); val sw = (w + s - 1) / s; val sh = (h + s - 1) / s
        val on = BooleanArray(sw * sh)
        for (y in 0 until h) for (x in 0 until w) if (a[y * w + x] > 40) on[y / s * sw + x / s] = true
        val (id, n) = Split.label(on, sw, sh, 0f); if (n < 2) return
        val size = IntArray(n + 1); id.forEach { size[it]++ }; size[0] = 0; val min = size.max() * 0.03f
        for (y in 0 until h) for (x in 0 until w) { val j = id[y / s * sw + x / s]; if (j > 0 && size[j] < min) a[y * w + x] = 0 }
    }
}
