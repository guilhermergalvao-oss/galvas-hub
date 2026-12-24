package com.galvas.cam

import android.graphics.*
import androidx.test.core.app.ApplicationProvider
import com.galvas.cam.core.Colors
import com.galvas.cam.core.Frame
import com.galvas.cam.core.Guide
import com.galvas.cam.media.Photos
import com.galvas.cam.post.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Desenha os modelos de verdade. Com CAM_FOTOS=<pasta> usa fotos dessa pasta (e *_cut.png como recorte);
 * com CAM_SAIDA=<pasta> salva o resultado para olhar.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = android.app.Application::class)
class PostTest {
    private val r = Renderer(ApplicationProvider.getApplicationContext())

    private fun fake(i: Int): Pair<Bitmap, Bitmap> {
        val b = Bitmap.createBitmap(300, if (i % 2 == 0) 400 else 220, Bitmap.Config.ARGB_8888); val cut = Bitmap.createBitmap(b.width, b.height, Bitmap.Config.ARGB_8888)
        b.eraseColor(0xFFB9B2A6.toInt())
        val p = Paint().apply { color = 0xFFC81420.toInt() }
        for (c in listOf(Canvas(b), Canvas(cut))) c.drawRect(b.width * 0.3f, b.height * 0.2f, b.width * 0.7f, b.height.toFloat(), p)
        return b to cut
    }

    private fun shots(): List<Shot> {
        val dir = System.getenv("CAM_FOTOS")?.let(::File)
        val src = dir?.listFiles()?.filter { it.name.endsWith(".jpg") }?.sorted()?.map { f ->
            BitmapFactory.decodeFile(f.path) to File(f.path.replace(".jpg", "_cut.png")).takeIf { it.exists() }?.let { BitmapFactory.decodeFile(it.path) }
        } ?: List(5) { fake(it) }
        return src.mapIndexed { i, (b, cut) ->
            val (px, h) = Photos.pixels(b, 48); val s = Guide.findSubject(Frame.fromArgb(px, 48, h))
            Shot(i + 1L, b, px, s?.cx ?: 0.5f, s?.cy ?: 0.5f, s?.confidence ?: 0f, s?.let { it.h * h / (it.w * 48f) } ?: 1f).apply { this.cut = cut; cutBox = cut?.let(Cutout::bounds) }
        }
    }
    private fun save(b: Bitmap, name: String) = System.getenv("CAM_SAIDA")?.let { d -> File(d).mkdirs(); File(d, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } }

    @Test fun `carrossel completo em todos os formatos`() {
        val list = shots(); val map = list.associateBy { it.id }; val accent = Colors.palette(list.map { it.tiny }).first()
        var id = 0L
        val pages = Director.carousel(list, accent, 11) { ++id }
        assertEquals(5, pages.size)
        for (f in Format.entries) pages.forEach { p -> val b = r.export(p, map, f); assertEquals(f.w, b.width); assertEquals(f.h, b.height); save(b, "carrossel_${f.name}_${p.template}") }
    }

    @Test fun `todos os modelos funcionam sem recorte e com uma foto so`() {
        val s = shots().first().apply { cut = null; cutBox = null }
        Templates.all.forEach { t -> save(r.export(Page(1, t.id, Director.fill(listOf(s.id), t.photos), 0xFF1D4E9E.toInt(), 3), mapOf(s.id to s), Format.Feed), "simples_${t.id}") }
    }

    @Test fun `modelos extras`() {
        val list = shots(); val map = list.associateBy { it.id }; val accent = Colors.palette(list.map { it.tiny }).first()
        listOf("capa", "reveladas", "tira").forEach { t -> save(r.export(Page(1, t, Director.fill(list.map { it.id }, Templates.byId(t).photos), accent, 8), map, Format.Feed), "extra_$t") }
    }

    @Test fun `pecas cabem na pagina em qualquer sorteio`() {
        for (t in Templates.all) for (f in Format.entries) for (seed in 1L..25L) {
            val p = Page(1, t.id, List(t.photos) { 1L }, 0, seed)
            r.layers(p, f.units, emptyMap()).filter { it is StickerLayer || it is PhotoLayer }.forEach { l ->
                assertTrue("${t.id}/${l.key} $f $seed ${l.box}", l.box.left >= -1 && l.box.right <= 1001 && l.box.top >= -1 && l.box.bottom <= f.units + 1)
            }
        }
    }

    @Test fun `toque acha a foto certa e o enquadramento nao sai da foto`() {
        val s = shots().first(); val p = Page(1, "xadrez", List(4) { s.id }, 0, 3)
        val l = r.layers(p, Format.Feed.units, mapOf(s.id to s)).filterIsInstance<PhotoLayer>()[1]
        assertEquals(l.key, r.hit(p, Format.Feed.units, mapOf(s.id to s), l.box.centerX(), l.box.centerY())?.key)
        val c = r.crop(s, r.inner(l), l, p.copy(adjust = mapOf(l.key to Adjust(2f, 9f, -9f))))
        assertTrue(c.left >= 0 && c.top >= 0 && c.right <= s.bitmap.width + 0.5f && c.bottom <= s.bitmap.height + 0.5f)
        assertEquals(r.inner(l).width() / r.inner(l).height(), c.width() / c.height(), 0.01f)
    }
}
