package com.galvas.cam.core

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * O "diretor" da câmera. Só matemática, sem IA e sem internet:
 * acha o assunto da foto pelo contraste de cor e de detalhe e compara com regras de composição.
 *
 * Este arquivo não usa nada do Android, então dá para testar no computador.
 */

/** Imagem pequena, já em pé. y em 0..1, u/v centrados em 0. */
class Frame(val w: Int, val h: Int, val y: FloatArray, val u: FloatArray, val v: FloatArray) {
    companion object {
        fun fromArgb(px: IntArray, w: Int, h: Int): Frame {
            val y = FloatArray(px.size); val u = FloatArray(px.size); val v = FloatArray(px.size)
            for (i in px.indices) {
                val r = (px[i] shr 16 and 255) / 255f
                val g = (px[i] shr 8 and 255) / 255f
                val b = (px[i] and 255) / 255f
                val l = 0.299f * r + 0.587f * g + 0.114f * b
                y[i] = l; u[i] = (b - l) * 0.564f; v[i] = (r - l) * 0.713f
            }
            return Frame(w, h, y, u, v)
        }
    }
}

/** Onde está o assunto, em frações da tela (0..1). */
data class Subject(
    val cx: Float, val cy: Float, val w: Float, val h: Float,
    val confidence: Float, val isFace: Boolean = false,
)

enum class Tip { LEVEL, DARK, BACKLIT, BLOWN, STEADY, ZOOM, CLOSER, FARTHER, MOVE, ANGLE, SEARCH, READY }

data class Advice(
    val tip: Tip,
    val text: String,
    val score: Int,
    val subject: Subject?,
    val targetX: Float, val targetY: Float,
    /** Zoom recomendado (absoluto) quando o conselho é de zoom. */
    val zoom: Float? = null,
)

/** O que os sensores dizem. roll: inclinação lateral em graus. pitch: 0 = em pé, 90 = apontando para o chão, negativo = para o céu. */
// turn: 0 = em pé, 1 = deitado girando para a direita, -1 = deitado girando para a esquerda.
data class Pose(val roll: Float = 0f, val pitch: Float = 0f, val shake: Float = 0f, val turn: Int = 0)

data class ZoomInfo(val now: Float = 1f, val min: Float = 1f, val max: Float = 4f)

object Guide {
    /** Mapa de saliência: o quanto cada ponto se destaca do resto. */
    fun saliency(f: Frame): FloatArray {
        val n = f.w * f.h
        val my = f.y.average().toFloat(); val mu = f.u.average().toFloat(); val mv = f.v.average().toFloat()
        val by = blur(f.y, f.w, f.h, 1); val bu = blur(f.u, f.w, f.h, 1); val bv = blur(f.v, f.w, f.h, 1)
        val edge = FloatArray(n)
        for (y in 1 until f.h - 1) for (x in 1 until f.w - 1) {
            val i = y * f.w + x
            edge[i] = abs(f.y[i + 1] - f.y[i - 1]) + abs(f.y[i + f.w] - f.y[i - f.w])
        }
        val e = blur(edge, f.w, f.h, 2)
        val s = FloatArray(n)
        for (y in 0 until f.h) for (x in 0 until f.w) {
            val i = y * f.w + x
            val dy = by[i] - my; val du = (bu[i] - mu) * 2.6f; val dv = (bv[i] - mv) * 2.6f
            val color = sqrt(dy * dy * 0.6f + du * du + dv * dv)
            // quem fica perto do meio tem um pouco mais de chance de ser o assunto
            val nx = (x + 0.5f) / f.w - 0.5f; val ny = (y + 0.5f) / f.h - 0.5f
            val center = exp(-(nx * nx + ny * ny) * 3.2f)
            s[i] = (color + e[i] * 0.45f) * center
        }
        return blur(s, f.w, f.h, 1)
    }

    fun findSubject(f: Frame): Subject? {
        val s = saliency(f)
        val mean = s.average().toFloat()
        var varSum = 0f
        for (a in s) varSum += (a - mean) * (a - mean)
        val sd = sqrt(varSum / s.size)
        val peak = s.max()
        if (peak < 0.045f || sd < 0.008f) return null // parede lisa, sem assunto
        val cut = mean + sd * 0.9f
        var sum = 0f; var sx = 0f; var sy = 0f; var count = 0
        for (y in 0 until f.h) for (x in 0 until f.w) {
            val a = s[y * f.w + x] - cut
            if (a > 0) { sum += a; sx += a * (x + 0.5f); sy += a * (y + 0.5f); count++ }
        }
        if (sum <= 0f) return null
        val cx = sx / sum; val cy = sy / sum
        var vx = 0f; var vy = 0f
        for (y in 0 until f.h) for (x in 0 until f.w) {
            val a = s[y * f.w + x] - cut
            if (a > 0) { vx += a * (x + 0.5f - cx) * (x + 0.5f - cx); vy += a * (y + 0.5f - cy) * (y + 0.5f - cy) }
        }
        val w = (sqrt(vx / sum) * 3.6f / f.w).coerceIn(0.06f, 1f)
        val h = (sqrt(vy / sum) * 3.6f / f.h).coerceIn(0.06f, 1f)
        // assunto concentrado = confiança alta; espalhado pela tela toda = baixa
        val conf = (1.25f - count.toFloat() / s.size * 2.2f - (w * h) * 0.5f).coerceIn(0f, 1f)
        return Subject(cx / f.w, cy / f.h, w, h, conf)
    }

    /** Melhor lugar para o assunto: rosto com os olhos no terço de cima; o resto vai para o meio ou o terço mais próximo. */
    fun target(s: Subject): Pair<Float, Float> {
        val x = when {
            s.w > 0.55f || abs(s.cx - 0.5f) < 0.09f -> 0.5f
            s.cx < 0.5f -> 1f / 3f
            else -> 2f / 3f
        }
        val y = when {
            s.isFace -> 0.36f
            s.h > 0.5f || abs(s.cy - 0.5f) < 0.09f -> 0.5f
            s.cy < 0.5f -> 1f / 3f
            else -> 2f / 3f
        }
        return x to y
    }

    fun advise(f: Frame, face: Subject?, pose: Pose, zoom: ZoomInfo, front: Boolean): Advice {
        val s = face ?: findSubject(f)?.takeIf { it.confidence > 0.25f }
        val mean = f.y.average().toFloat()
        val blown = f.y.count { it > 0.97f }.toFloat() / f.y.size
        val (tx, ty) = s?.let { target(it) } ?: (0.5f to 0.5f)
        val flat = pose.pitch > 65f // fotografando de cima: "torto" não faz sentido
        val roll = if (flat) 0f else pose.roll

        // luz atrás do assunto
        var backlit = false
        if (s != null) {
            var inS = 0f; var nIn = 0; var out = 0f; var nOut = 0
            for (y in 0 until f.h) for (x in 0 until f.w) {
                val fx = (x + 0.5f) / f.w; val fy = (y + 0.5f) / f.h
                if (abs(fx - s.cx) < s.w / 2 && abs(fy - s.cy) < s.h / 2) { inS += f.y[y * f.w + x]; nIn++ } else { out += f.y[y * f.w + x]; nOut++ }
            }
            if (nIn > 0 && nOut > 0) backlit = inS / nIn < 0.28f && out / nOut > 0.6f && s.isFace
        }

        val dist = if (s == null) 0.25f else hypot(tx - s.cx, ty - s.cy)
        val size = s?.let { if (it.isFace) it.h else max(it.w, it.h) } ?: 0f
        val ideal = if (s?.isFace == true) 0.24f else 0.62f
        val ratio = if (size > 0) ideal / size else 1f

        // nota de 0 a 100: cada problema desconta um pouco
        var score = 100f
        score -= min(abs(roll) * 3f, 24f)
        score -= min(dist * 110f, 28f)
        score -= if (ratio > 1.35f || ratio < 0.7f) min(abs(ratio - 1f) * 18f, 18f) else 0f
        if (mean < 0.2f) score -= 20f else if (mean < 0.28f) score -= 8f
        if (blown > 0.18f) score -= 14f
        if (backlit) score -= 14f
        if (pose.shake > 0.6f) score -= 12f
        if (s == null) score -= 12f
        val sc = score.toInt().coerceIn(5, 100)

        fun out(t: Tip, text: String, z: Float? = null) = Advice(t, text, sc, s, tx, ty, z)

        if (mean < 0.16f) return out(Tip.DARK, "Está escuro. Procure mais luz ou ligue o flash")
        if (abs(roll) in 2.5f..40f)
            return out(Tip.LEVEL, if (roll > 0) "Gire o celular um pouco para a esquerda" else "Gire o celular um pouco para a direita")
        if (backlit) return out(Tip.BACKLIT, "A luz está atrás. Dê a volta e deixe ela de frente")
        if (blown > 0.25f) return out(Tip.BLOWN, "Muita luz. Arraste o sol para baixo na tela")
        if (s == null) return out(Tip.SEARCH, "Aponte para o assunto da foto")
        if (s.isFace && pose.pitch > 18f) return out(Tip.ANGLE, "Abaixe o celular até a altura do peito")
        if (s.isFace && pose.pitch < -18f) return out(Tip.ANGLE, "Suba o celular até a altura do rosto")
        if (!s.isFace && pose.pitch in 58f..80f) return out(Tip.ANGLE, "Incline mais, até ficar bem de cima")
        if (ratio < 0.68f) {
            val z = zoom.now * ratio
            return if (z >= zoom.min && zoom.now > zoom.min + 0.05f) out(Tip.ZOOM, "Diminua o zoom", max(z, zoom.min))
            else out(Tip.FARTHER, "Dê um passo para trás")
        }
        if (ratio > 1.4f) {
            val z = zoom.now * min(ratio, 2.2f)
            // zoom digital perde qualidade: acima de 2x vale mais andar
            return if (z <= min(2f, zoom.max)) out(Tip.ZOOM, "Aproxime com o zoom", z)
            else out(Tip.CLOSER, "Chegue mais perto")
        }
        if (dist > 0.075f) {
            // com o celular deitado, "cima" e "lado" trocam de lugar para quem está segurando
            val px = tx - s.cx; val py = ty - s.cy
            val dx = when (pose.turn) { 1 -> -py; -1 -> py; else -> px }
            val dy = when (pose.turn) { 1 -> px; -1 -> -px; else -> py }
            val text = if (abs(dx) > abs(dy)) when {
                front -> if (dx > 0) "Vá um pouco para a direita" else "Vá um pouco para a esquerda"
                else -> if (dx > 0) "Vire o celular um pouco para a esquerda" else "Vire o celular um pouco para a direita"
            } else if (dy > 0) "Aponte um pouco mais para cima" else "Aponte um pouco mais para baixo"
            return out(Tip.MOVE, text)
        }
        if (pose.shake > 0.6f) return out(Tip.STEADY, "Segure firme")
        return out(Tip.READY, "Perfeito. Pode tirar!")
    }

    fun blur(src: FloatArray, w: Int, h: Int, r: Int): FloatArray {
        val t = FloatArray(src.size); val o = FloatArray(src.size)
        for (y in 0 until h) for (x in 0 until w) {
            var s = 0f; var n = 0
            for (k in max(0, x - r)..min(w - 1, x + r)) { s += src[y * w + k]; n++ }
            t[y * w + x] = s / n
        }
        for (y in 0 until h) for (x in 0 until w) {
            var s = 0f; var n = 0
            for (k in max(0, y - r)..min(h - 1, y + r)) { s += t[k * w + x]; n++ }
            o[y * w + x] = s / n
        }
        return o
    }
}

/** Evita que a dica e os desenhos fiquem pulando na tela. */
class Steady(private val dwellMs: Long = 900) {
    private var shown: Advice? = null
    private var since = 0L
    private var sx = 0f; private var sy = 0f; private var sw = 0f; private var sh = 0f
    private var score = 0f

    fun next(a: Advice, now: Long): Advice {
        val prev = shown
        val keep = prev != null && prev.text != a.text && now - since < dwellMs
        if (prev == null || (!keep && prev.text != a.text)) since = now
        val s = a.subject
        val smooth = if (s == null) null else {
            val k = if (prev?.subject == null || prev.subject.isFace != s.isFace) 1f else 0.35f
            sx += (s.cx - sx) * k; sy += (s.cy - sy) * k; sw += (s.w - sw) * k; sh += (s.h - sh) * k
            s.copy(cx = sx, cy = sy, w = sw, h = sh)
        }
        score = if (prev == null) a.score.toFloat() else score + (a.score - score) * 0.3f
        val base = if (keep) a.copy(tip = prev!!.tip, text = prev.text, zoom = prev.zoom) else a
        return base.copy(subject = smooth, score = score.toInt()).also { shown = it }
    }
}
