package com.galvas.cam

import com.galvas.cam.core.*
import org.junit.Assert.*
import org.junit.Test
import java.util.Random
import kotlin.math.abs

/** A parte que pensa: guia, Turbo e cores. */
class CoreTest {
    private val gray = 0xFF9A9A98.toInt()
    private val red = 0xFFC81420.toInt()

    /** Fundo cinza com um quadrado vermelho centrado em (cx, cy). */
    private fun scene(cx: Float, cy: Float, size: Float, bg: Int = gray, fg: Int = red): Frame {
        val w = 48; val h = 64
        val px = IntArray(w * h) { i -> val x = (i % w + 0.5f) / w; val y = (i / w + 0.5f) / h; if (abs(x - cx) < size / 2 && abs(y - cy) < size / 2) fg else bg }
        return Frame.fromArgb(px, w, h)
    }
    private fun advise(f: Frame, pose: Pose = Pose(), front: Boolean = false, face: Subject? = null, zoom: ZoomInfo = ZoomInfo()) = Guide.advise(f, face, pose, zoom, front)

    @Test fun `acha o assunto onde ele esta`() {
        for ((x, y) in listOf(0.5f to 0.5f, 0.3f to 0.35f, 0.7f to 0.6f)) {
            val s = Guide.findSubject(scene(x, y, 0.3f))!!
            assertEquals(x, s.cx, 0.08f); assertEquals(y, s.cy, 0.08f)
        }
    }

    @Test fun `parede lisa nao tem assunto`() {
        val f = Frame.fromArgb(IntArray(48 * 64) { gray }, 48, 64)
        assertNull(Guide.findSubject(f)); assertEquals(Tip.SEARCH, advise(f).tip)
    }

    @Test fun `assunto grande e centralizado esta pronto`() = assertEquals(Tip.READY, advise(scene(0.5f, 0.5f, 0.5f)).tip)

    @Test fun `celular torto avisa o lado certo`() {
        val f = scene(0.5f, 0.5f, 0.5f)
        assertTrue(advise(f, Pose(roll = 8f)).text.contains("esquerda")); assertTrue(advise(f, Pose(roll = -8f)).text.contains("direita"))
        assertNotEquals(Tip.LEVEL, advise(f, Pose(roll = 8f, pitch = 85f)).tip) // de cima não existe torto
    }

    @Test fun `escuro vem antes de tudo`() = assertEquals(Tip.DARK, advise(scene(0.5f, 0.5f, 0.5f, 0xFF0A0A0A.toInt(), 0xFF300508.toInt()), Pose(roll = 10f)).tip)

    @Test fun `direcao do movimento`() {
        val f = scene(0.5f, 0.5f, 0.5f)
        val face = Subject(0.5f, 0.6f, 0.2f, 0.24f, 1f, true) // rosto baixo demais: precisa subir na tela
        assertEquals("Aponte um pouco mais para baixo", advise(f, face = face).text)
        val side = Subject(0.16f, 0.36f, 0.2f, 0.24f, 1f, true) // muito à esquerda: tem que ir para a direita na tela
        assertEquals("Vire o celular um pouco para a esquerda", advise(f, face = side).text)
        assertEquals("Vá um pouco para a direita", advise(f, face = side, front = true).text)
    }

    @Test fun `zoom pequeno sugere zoom, grande demais manda andar`() {
        val f = scene(0.5f, 0.36f, 0.2f)
        val small = Subject(0.5f, 0.36f, 0.1f, 0.15f, 1f, true)
        val a = advise(f, face = small); assertEquals(Tip.ZOOM, a.tip); assertEquals(1.6f, a.zoom!!, 0.05f)
        assertEquals(Tip.CLOSER, advise(f, face = small.copy(h = 0.06f)).tip)
        assertEquals(Tip.FARTHER, advise(f, face = small.copy(h = 0.6f)).tip)
    }

    @Test fun `dica nao fica pulando`() {
        val s = Steady(900); val a = advise(scene(0.5f, 0.5f, 0.5f)); val b = a.copy(tip = Tip.DARK, text = "outra")
        s.next(a, 0); assertEquals(a.text, s.next(b, 300).text); assertEquals("outra", s.next(b, 1000).text)
    }

    private fun turbo(px: IntArray, w: Int, h: Int, step: Int, k: Float = 1f): IntArray {
        val r = Enhance.analyze(px, w, h, px, w, h); val out = IntArray(w * h)
        for (y in 0 until h step step) {
            val y1 = minOf(h, y + step); val t = maxOf(0, y - Enhance.HALO); val b = minOf(h, y1 + Enhance.HALO)
            val part = IntArray(w * (y1 - y))
            Enhance.strip(px.copyOfRange(t * w, b * w), t, b - t, w, h, y, y1, part, r, k); part.copyInto(out, y * w)
        }
        return out
    }
    private fun noisy(w: Int, h: Int): IntArray { val r = Random(3); return IntArray(w * h) { i -> val b = if (i % w < w / 2) 70 else 130; val v = (b + r.nextGaussian() * 9).toInt().coerceIn(0, 255); (255 shl 24) or (v shl 16) or (v shl 8) or v } }
    private fun rough(px: IntArray, w: Int, h: Int): Double { var s = 0.0; var n = 0; for (y in 4 until h - 4) for (x in 4 until w / 2 - 6) { s += abs((px[y * w + x] and 255) - (px[y * w + x + 1] and 255)); n++ }; return s / n }

    @Test fun `turbo limpa granulado e mantem a borda`() {
        val w = 160; val h = 120; val px = noisy(w, h); val o = turbo(px, w, h, 40)
        // compara o granulado com o contraste da borda, porque o Turbo também aumenta o contraste
        fun edge(p: IntArray) = (10 until 110).map { (p[it * w + w / 2 + 2] and 255) - (p[it * w + w / 2 - 3] and 255) }.average()
        val before = rough(px, w, h) / edge(px); val after = rough(o, w, h) / edge(o)
        assertTrue("antes $before depois $after", after < before * 0.6)
        assertTrue(edge(o) >= edge(px))
    }

    @Test fun `turbo nao deixa emenda entre as faixas`() { val w = 100; val h = 130; val px = noisy(w, h); assertArrayEquals(turbo(px, w, h, h), turbo(px, w, h, 17)) }

    @Test fun `turbo zerado nao muda a foto`() {
        val px = noisy(80, 80); val o = turbo(px, 80, 80, 80, 0f)
        for (i in px.indices) assertEquals((px[i] and 255).toDouble(), (o[i] and 255).toDouble(), 1.0)
    }

    @Test fun `cor dominante ganha da pele e do cinza`() {
        val skin = 0xFFC69676.toInt()
        val px = IntArray(1000) { when { it < 150 -> red; it < 500 -> skin; else -> gray } }
        val c = Colors.hsv(Colors.palette(listOf(px)).first())
        assertTrue("matiz ${c[0]}", c[0] > 345 || c[0] < 12)
        assertEquals(Colors.INK, Colors.palette(listOf(IntArray(100) { gray })).first())
    }
}
