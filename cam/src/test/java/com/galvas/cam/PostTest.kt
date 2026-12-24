package com.galvas.cam

import android.graphics.*
import androidx.test.core.app.ApplicationProvider
import com.galvas.cam.core.Colors
import com.galvas.cam.post.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Desenha os modelos de verdade, com bonecos no lugar de gente. Com CAM_SAIDA=<pasta> salva o resultado para olhar.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = android.app.Application::class)
class PostTest {
    private val r = Renderer(ApplicationProvider.getApplicationContext())

    private fun shots(): List<Shot> = listOf(
        Scene(listOf(Doll(230f, 780f, 640f, 0xFFC81420.toInt()))), Scene(listOf(Doll(380f, 900f, 860f, 0xFF2D62B8.toInt(), lean = 0.05f)), wall = 0xFFB51F28.toInt()),
        Scene(emptyList(), 800, 600, 0xFF8FA6B5.toInt()), Scene(listOf(Doll(300f, 740f, 560f, 0xFFE8A81C.toInt(), armsUp = true)), wall = 0xFFC9C2B6.toInt()), Scene(listOf(Doll(300f, 760f, 600f, 0xFF2F6B4A.toInt(), lean = 0.2f)), wall = 0xFFA03038.toInt()),
    ).mapIndexed { i, s -> s.shot(i + 1L).apply { cut?.let { clean[-1] = Craft.erase(bitmap, it) } } }
    private fun save(b: Bitmap, name: String) = System.getenv("CAM_SAIDA")?.let { d -> File(d).mkdirs(); File(d, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } }

    @Test fun `carrossel completo em todos os formatos`() {
        val list = shots(); val map = list.associateBy { it.id }; val accent = Colors.palette(list.map { it.tiny }).first()
        var id = 0L
        val pages = Director.carousel(list, accent, 11) { ++id }
        assertEquals(5, pages.size)
        for (f in Format.entries) pages.forEach { p -> val b = r.export(p, map, f); assertEquals(f.w, b.width); assertEquals(f.h, b.height); save(b, "carrossel_${f.name}_${p.template}") }
    }

    @Test fun `todos os modelos funcionam sem recorte e com uma foto so`() {
        val s = shots().first().apply { cut = null }
        Templates.all.forEach { t -> save(r.export(Page(1, t.id, Director.fill(listOf(s.id), t.photos), 0xFF1D4E9E.toInt(), 3), mapOf(s.id to s), Format.Feed), "simples_${t.id}") }
    }

    @Test fun `todos os modelos completos`() {
        val list = shots(); val map = list.associateBy { it.id }; val accent = Colors.palette(list.map { it.tiny }).first()
        Templates.shown.map { it.id }.forEach { t -> save(r.export(Page(1, t, Director.fill(list.map { it.id }, Templates.byId(t).photos), accent, 8), map, Format.Feed), "modelo_$t") }
    }

    @Test fun `pecas cabem na pagina em qualquer sorteio`() {
        for (t in Templates.all) for (f in Format.entries) for (seed in 1L..25L) {
            val p = Page(1, t.id, List(t.photos) { 1L }, 0, seed)
            r.layers(p, f.units, emptyMap()).filter { it is StickerLayer || it is PhotoLayer }.forEach { l ->
                // o centro de toda peça tem que ficar na página, senão não dá para pegar com o dedo
                assertTrue("${t.id}/${l.key} $f $seed ${l.box}", l.box.centerX() in 0f..1000f && l.box.centerY() in 0f..f.units)
            }
        }
    }

    @Test fun `toque acha a foto certa e o enquadramento nao sai da foto`() {
        val s = shots().first(); val p = Page(1, "xadrez", List(4) { s.id }, 0, 3)
        val l = r.layers(p, Format.Feed.units, mapOf(s.id to s)).filterIsInstance<PhotoLayer>()[1]
        val m = mapOf(s.id to s); assertEquals(l.key, r.hits(p, Format.Feed.units, m, l.box.centerX(), l.box.centerY()).first().key)
        val q = p.copy(adjust = mapOf(l.key to Adjust(2f, 9f, -9f))); val (c, d) = r.view(l, q, m, r.layers(q, Format.Feed.units, m))!!
        assertTrue(c.left >= 0 && c.top >= 0 && c.right <= s.bitmap.width + 0.5f && c.bottom <= s.bitmap.height + 0.5f)
        assertEquals(d.width() / d.height(), c.width() / c.height(), 0.01f)
    }
}
