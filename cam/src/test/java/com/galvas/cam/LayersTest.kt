package com.galvas.cam

import android.graphics.*
import androidx.test.core.app.ApplicationProvider
import com.galvas.cam.core.*
import com.galvas.cam.post.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import kotlin.math.abs

/** Camadas, duas pessoas, troca de lugar e roupas. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = android.app.Application::class)
class LayersTest {
    private val r = Renderer(ApplicationProvider.getApplicationContext()); private val u = Format.Feed.units
    private fun save(b: Bitmap, name: String) = System.getenv("CAM_SAIDA")?.let { d -> File(d).mkdirs(); File(d, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } }
    private val me = Doll(300f, 760f, 600f, 0xFF2D62B8.toInt())
    private fun diff(a: Int, b: Int) = listOf(0, 8, 16).sumOf { abs((a shr it and 255) - (b shr it and 255)) }

    @Test fun `caixa de tras pode ser movida e nada mais sai do lugar`() {
        val s = Scene(listOf(me)).shot(1); val m = mapOf(1L to s)
        val p = Page(1, "reveladas", listOf(1L, 1L, 1L), 0, 3)
        val list = r.layers(p, u, m); val before = list.associate { it.key to r.spot(it, p, m, list).box }
        val q = p.copy(adjust = mapOf("foto1" to Adjust(dx = 200f, dy = -50f, size = 0.5f, turn = 20f))); val after = r.layers(q, u, m)
        val f = r.spot(after.first { it.key == "foto1" }, q, m, after)
        assertEquals(before["foto1"]!!.centerX() + 200, f.box.centerX(), 0.5f); assertEquals(before["foto1"]!!.width() / 2, f.box.width(), 0.5f)
        for (l in after) if (l.key != "foto1") assertEquals(before[l.key], r.spot(l, q, m, after).box)
        // ela está atrás da foto 2, mas a peça escolhida responde ao toque na caixa inteira
        val b = f.box; assertTrue(r.touches(after.first { it.key == "foto1" }, q, m, after, b.centerX(), b.centerY(), loose = true))
    }

    @Test fun `peca nova fica na frente e a ordem escolhida vale`() {
        val s = Scene(listOf(me)).shot(1); val m = mapOf(1L to s)
        val p = Page(1, "capa", listOf(1L), 0xFF1D4E9E.toInt(), 3, extras = listOf(Extra("extra1", Extra.Kind.Sticker, sticker = "estrelas")))
        assertEquals("extra1", r.layers(p, u, m).last().key)
        val hit = r.hits(p, u, m, 500f, u / 2); assertEquals("extra1", hit.first().key); assertTrue(hit.any { it.key == "foto1" })
        val q = p.copy(order = listOf("foto1", "extra1", "titulo", "recorte1", "frase")); assertEquals(listOf("foto1", "extra1", "titulo", "recorte1", "frase"), r.layers(q, u, m).map { it.key })
        // atrás da pessoa, o miolo da estrela some; na frente, aparece
        val a = r.export(p, m, Format.Feed); val b = r.export(q, m, Format.Feed); assertNotEquals(a.getPixel(706, 930), b.getPixel(706, 930))
    }

    @Test fun `todos os adesivos desenham`() {
        val s = Scene(listOf(me)).shot(1); val m = mapOf(1L to s); val back = Bitmap.createBitmap(1500, 1500, Bitmap.Config.ARGB_8888); back.eraseColor(0xFF6E8A9A.toInt()); val c = Canvas(back)
        Decals.all.forEachIndexed { i, d ->
            val one = Bitmap.createBitmap(300, 300, Bitmap.Config.ARGB_8888); val w = minOf(270f, 270f * d.aspect); val h = w / d.aspect
            d.draw(r.stickers, Canvas(one), RectF(150 - w / 2, 150 - h / 2, 150 + w / 2, 150 + h / 2), Ink(0xFFC4121A.toInt(), 5, m[1L]) { k -> d.fields.first { it.key == k }.start })
            val px = IntArray(90000); one.getPixels(px, 0, 300, 0, 0, 300, 300); assertTrue(d.id, px.count { it ushr 24 > 40 } > 300)
            c.drawBitmap(one, i % 5 * 300f, i / 5 * 250f, null)
        }
        save(back, "adesivos")
    }

    @Test fun `apagar a pessoa deixa a parede de tijolo`() {
        val s = Scene(listOf(me)); val t = System.nanoTime(); val out = Craft.erase(s.photo, s.all!!); println("apagar: ${(System.nanoTime() - t) / 1_000_000} ms")
        var before = 0L; var after = 0L; var n = 0
        for (y in 0 until s.h step 4) for (x in 0 until s.w step 4) if (diff(s.photo.getPixel(x, y), s.back.getPixel(x, y)) > 40) { before += diff(s.photo.getPixel(x, y), s.back.getPixel(x, y)); after += diff(out.getPixel(x, y), s.back.getPixel(x, y)); n++ }
        save(out, "apagado"); assertTrue("sobrou ${after / n} de ${before / n}", after < before * 0.3)
        assertEquals(s.photo.getPixel(20, 20), out.getPixel(20, 20))
    }

    @Test fun `duas pessoas grudadas sao separadas pelo rosto`() {
        val a = Doll(220f, 760f, 600f, 0xFF2D62B8.toInt()); val b = Doll(390f, 760f, 560f, 0xFFC4121A.toInt()); val s = Scene(listOf(a, b))
        val parts = Crowd.divide(s.all!!, emptyList(), listOf(a.face(600, 800), b.face(600, 800)), 600, 800)
        assertEquals(2, parts.size); assertTrue(parts[0].box.centerX() < parts[1].box.centerX())
        // cada um ficou com a própria camisa e sem a do outro
        fun has(p: Piece, col: Int): Int { val px = IntArray(p.bitmap.width * p.bitmap.height); p.bitmap.getPixels(px, 0, p.bitmap.width, 0, 0, p.bitmap.width, p.bitmap.height); return px.count { it ushr 24 > 200 && diff(it, col) < 20 } }
        assertTrue(has(parts[0], a.shirt) > 20 * has(parts[0], b.shirt)); assertTrue(has(parts[1], b.shirt) > 20 * has(parts[1], a.shirt))
        assertTrue(Crowd.divide(s.all!!, emptyList(), listOf(a.face(600, 800)), 600, 800).isEmpty())
        // versão só com a pessoa 1: a 2 some da foto e do recorte
        val shot = s.shot(1); shot.clean[100] = Craft.erase(s.photo, s.each[1], listOf(s.each[0])); val m = mapOf(1L to shot)
        save(r.export(Page(1, "contorno", listOf(1L), 0, 3), m, Format.Feed), "dupla_juntos"); save(r.export(Page(1, "contorno", listOf(1L), 0, 3, who = mapOf(1L to 0)), m, Format.Feed), "dupla_so1")
    }

    @Test fun `ao tirar uma pessoa nao sobra nem se copia ninguem`() {
        val a = Doll(200f, 780f, 600f, 0xFFC81420.toInt()); val b = Doll(400f, 780f, 580f, 0xFF2D62B8.toInt()); val s = Scene(listOf(a, b)); val alone = Scene(listOf(a)).photo
        val out = Craft.erase(s.photo, s.each[1], listOf(s.each[0])); save(out, "tirou_um"); val was = s.each[1].box; var bad = 0; var n = 0
        for (y in was.top until was.bottom step 3) for (x in was.left until was.right step 3) { n++; val p = out.getPixel(x, y); if (diff(p, alone.getPixel(x, y)) > 110) bad++ }
        assertTrue("$bad de $n", bad < n * 0.05)
    }

    private fun alpha(s: Scene) = s.all!!.let { p -> val b = Bitmap.createBitmap(s.w, s.h, Bitmap.Config.ARGB_8888); Canvas(b).drawBitmap(p.bitmap, null, p.box, null); IntArray(s.w * s.h).also { b.getPixels(it, 0, s.w, 0, 0, s.w, s.h) }.map { it ushr 24 }.toIntArray() }

    @Test fun `recorte picotado e recusado e o limpo passa`() {
        val s = Scene(listOf(Doll(200f, 780f, 600f, 0xFFC81420.toInt()), Doll(430f, 780f, 580f, 0xFF2D62B8.toInt()))); val a = alpha(s); assertTrue(Mask.good(a, s.w, s.h)); println("limpo ${Mask.rough(a, s.w, s.h)}")
        // como no print: faixas somem e outras viram um ponto sim, um ponto não
        val r = java.util.Random(3); val bad = a.copyOf(); var y = 0
        while (y < s.h) { val n = 2 + r.nextInt(12); val mode = r.nextInt(4); for (yy in y until minOf(s.h, y + n)) for (x in 0 until s.w) { val i = yy * s.w + x; if (mode == 0) bad[i] = 0; if (mode == 1) bad[i] = if ((x + yy) % 2 == 0) 255 else 0 }; y += n }
        println("picotado ${Mask.rough(bad, s.w, s.h)}"); assertFalse(Mask.good(bad, s.w, s.h)); assertFalse(Mask.good(IntArray(a.size), s.w, s.h))
    }

    @Test fun `duas pessoas afastadas sao separadas e uma sozinha nao`() {
        val s = Scene(listOf(Doll(150f, 780f, 600f, 0xFFC81420.toInt()), Doll(440f, 780f, 580f, 0xFF2D62B8.toInt()))); val p = Crowd.people(s.photo, alpha(s), emptyList())!!; assertEquals(2, p.each.size)
        val o = Scene(listOf(me)); val a = alpha(o); for (y in 400 until 420) for (x in 0 until o.w) a[y * o.w + x] = 0; a[5] = 255
        val q = Crowd.people(o.photo, a, emptyList())!!; assertTrue(q.each.isEmpty()); assertEquals(o.all!!.box.left.toFloat(), q.all.box.left.toFloat(), 10f)
    }

    @Test fun `pessoa que ocupa quase tudo vira fundo suave`() {
        val s = Scene(listOf(Doll(300f, 1500f, 1500f, 0xFFC4121A.toInt()))); val out = Craft.erase(s.photo, s.all!!); save(out, "apagado_grande")
        val c = out.getPixel(300, 500); assertTrue(Integer.toHexString(c), diff(c, 0xFFC4121A.toInt()) > 200)
        assertTrue((0 until 100).all { diff(out.getPixel(250 + it, 500), out.getPixel(251 + it, 500)) < 12 })
    }

    @Test fun `selfie entra pelo rosto`() {
        val ref = Scene(listOf(Doll(350f, 1300f, 1150f, 0xFFC4121A.toInt()))); val mine = Scene(listOf(Doll(280f, 1900f, 1700f, 0xFF2D62B8.toInt())), wall = 0xFF7FA08A.toInt())
        val a = ref.shot(1); val b = mine.shot(2); a.bodies.clear(); b.bodies.clear(); a.clean[-1] = Craft.erase(ref.photo, ref.all!!)
        val p = Page(1, "troca", listOf(1, 2), 0, 3); val m = mapOf(1L to a, 2L to b); val list = r.layers(p, u, m); val box = r.spot(list.first { it.key == "eu" }, p, m, list).box; val k = 1000f / 600
        assertTrue(box.top in ref.all!!.box.top * k - 20f..ref.all!!.box.top * k + 200f); assertTrue(box.bottom >= ref.all!!.box.bottom * k - 2); save(r.export(p, m, Format.Feed), "troca_selfie")
    }

    @Test fun `eu entro no lugar e na pose da referencia`() {
        val other = Doll(380f, 740f, 480f, 0xFFC4121A.toInt(), lean = 0.12f); val ref = Scene(listOf(other)); val mine = Scene(listOf(Doll(250f, 780f, 700f, 0xFF2D62B8.toInt(), lean = 0.12f)), wall = 0xFF7FA08A.toInt())
        val a = ref.shot(1); val b = mine.shot(2); a.clean[-1] = Craft.erase(ref.photo, ref.all!!)
        val p = Page(1, "troca", listOf(1, 2), 0, 3); val m = mapOf(1L to a, 2L to b); val list = r.layers(p, u, m)
        val box = r.spot(list.first { it.key == "eu" }, p, m, list).box; val k = 1000f / 600; val want = ref.all!!.box
        assertEquals(want.left * k, box.left, 12f); assertEquals(want.top * k, box.top, 12f); assertEquals(want.bottom * k, box.bottom, 12f)
        save(r.export(p, m, Format.Feed), "troca"); save(ref.photo, "troca_ref")
    }

    @Test fun `roupas soltas sao separadas e vestidas`() {
        val parts = Craft.pieces(lookPhoto()); assertEquals(setOf(Wear.Top, Wear.Pants, Wear.Shoes), parts.map { it.second }.toSet()); assertEquals(3, parts.size)
        for ((name, d) in listOf("reto" to me, "torto" to Doll(260f, 760f, 600f, 0xFF999999.toInt(), lean = 0.22f, armsUp = true))) {
            val s = Scene(listOf(d)); val shot = s.shot(1); val m = HashMap<Long, Shot>(); m[1] = shot; var id = 2L
            parts.sortedBy { listOf(Wear.Shoes, Wear.Pants, Wear.Top).indexOf(it.second) }.forEach { (p, w) -> val g = Garment(p, w, 1); m[id] = Shot(id, s.photo, shot.tiny, .5f, .5f, 0f, made = true).apply { cut = Piece.of(Craft.wear(g, d.body(), s.w, s.h), minShare = 0.0003f); garment = g }; id++ }
            val out = r.export(Page(1, "vestir", (1 until id).toList(), 0, 3), m, Format.Feed); save(out, "vestir_$name")
            val b = d.body(); val k = 1440f / 600
            val chest = out.getPixel(((b.x[1] + b.x[2]) / 2 * k).toInt(), ((b.y[1] + (b.y[7] - b.y[1]) * 0.25f) * k).toInt()); assertTrue("peito ${Integer.toHexString(chest)}", diff(chest, 0xFF1F7A4C.toInt()) < 60)
            val knee = out.getPixel((b.x[Body.KL] * k).toInt(), (b.y[Body.KL] * k).toInt()); assertTrue("joelho ${Integer.toHexString(knee)}", diff(knee, 0xFF2B2B33.toInt()) < 60)
        }
        assertTrue(Craft.pieces(Scene(listOf(me)).photo).isEmpty() || Craft.pieces(Scene(listOf(me)).photo).size < 8)
    }

    @Test fun `look vestido em outra pessoa vem sem a cabeca`() {
        val o = Doll(300f, 760f, 640f, 0xFFC4121A.toInt(), lean = -0.1f); val s = Scene(listOf(o)); val g = Craft.clothes(s.photo, s.all!!, o.body())!!
        assertTrue(g.box.top > o.body().y[0] + 30)
        val w = Craft.wear(Garment(g, Wear.Top, 1, o.body()), me.body(), 600, 800); save(w, "look_pessoa"); val b = me.body()
        assertTrue(diff(w.getPixel(((b.x[1] + b.x[2]) / 2).toInt(), ((b.y[1] + b.y[7]) / 2).toInt()), 0xFFC4121A.toInt()) < 40)
    }
}
