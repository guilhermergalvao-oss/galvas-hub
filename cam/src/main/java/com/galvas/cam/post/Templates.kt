package com.galvas.cam.post

import android.graphics.Canvas
import android.graphics.RectF
import com.galvas.cam.core.Colors
import java.util.Random

/** Uma peça da montagem. As medidas usam largura 1000; a altura depende do formato. */
sealed class Layer { abstract val key: String; abstract val box: RectF; open val angle: Float = 0f }

class PhotoLayer(
    override val key: String, val slot: Int, override val box: RectF,
    val gray: Boolean = false, val border: Float = 0f, val borderColor: Int = 0, val bottomBorder: Float = border,
    override val angle: Float = 0f, val shadow: Boolean = false,
) : Layer()

/** Recorte sem fundo. Com [over] ele fica exatamente em cima da mesma pessoa na foto [over]; sem, fica solto na página. */
class CutLayer(override val key: String, val slot: Int, override val box: RectF, val over: String? = null) : Layer()

class StickerLayer(
    override val key: String, val name: String, override val box: RectF, override val angle: Float = 0f,
    val textKeys: List<String> = emptyList(), val draw: Stickers.(Canvas, RectF) -> Unit,
) : Layer()

class BackLayer(override val key: String, override val box: RectF, val paper: Boolean, val color: Int) : Layer()

/** O que um modelo recebe para se montar. */
class Kit(val page: Page, val h: Float, /** Posição horizontal (0..1) do assunto de cada foto. */ val focus: (Int) -> Float) {
    val rnd = Random(page.seed)
    val accent = page.accent
    fun text(key: String, default: String) = page.texts[key] ?: default
    fun vary(range: Float) = (rnd.nextFloat() - 0.5f) * 2 * range
    fun full() = RectF(0f, 0f, 1000f, h)
}

class Template(
    val id: String, val name: String, val photos: Int,
    /** Quantas dessas fotos precisam de recorte de fundo (índices). */
    val cuts: List<Int> = emptyList(),
    val texts: List<Triple<String, String, String>> = emptyList(), // chave, rótulo, texto inicial
    val build: Kit.() -> List<Layer>,
)

private fun box(l: Float, t: Float, r: Float, b: Float) = RectF(l, t, r, b)

object Templates {
    val all = listOf(
        // 1. Papel amassado com foto em cima, detalhe embaixo com o foco da câmera
        Template("papel", "Papel", 2) {
            val m = h * 0.5f
            val left = rnd.nextBoolean()
            listOf(
                BackLayer("fundo", box(0f, 0f, 1000f, m), true, accent),
                PhotoLayer("foto1", 0, box(96f, m * 0.17f, 904f, m * 0.935f)),
                PhotoLayer("foto2", 1, box(0f, m, 1000f, h)),
                StickerLayer("estrelas", "Estrelas", if (left) box(14f, 0f, 200f, 200f) else box(800f, 0f, 986f, 200f), vary(6f)) { c, b -> stars(c, b, page.seed) },
                StickerLayer("foco", "Foco", (if (left) 250f else 600f).let { x -> box(x - 100f, m * 1.22f, x + 160f, m * 1.6f) }) { c, b -> focus(c, b) },
            )
        },
        // 2. Foto inteira, amostra de cor rasgada e os modos do celular atrás da pessoa
        Template(
            "modos", "Modos", 1, cuts = listOf(0),
            texts = listOf(
                Triple("m1", "Modo 1", "Não perturbe"), Triple("m2", "Modo 2", "Pessoal"), Triple("m3", "Modo 3", "Dormir"), Triple("m4", "Modo ligado", "só eu"),
                Triple("cor", "Nome da cor", "cor do dia"),
            ),
        ) {
            // os modos vão para o lado com mais espaço livre
            val right = focus(0) <= 0.52f
            val x = if (right) 555f else 60f
            val sx = if (right) 90f else 560f
            val top = h * (0.075f + rnd.nextFloat() * 0.03f)
            listOf(
                PhotoLayer("foto1", 0, full()),
                StickerLayer("amostra", "Amostra de cor", box(sx, h * 0.38f, sx + 350f, h * 0.38f + 430f), vary(5f), listOf("cor")) { c, b -> swatch(c, b, accent, text("cor", "cor do dia"), page.seed) },
                StickerLayer("modos", "Modos do celular", box(x, top, x + 385f, top + 450f), 0f, listOf("m1", "m2", "m3", "m4")) { c, b ->
                    pills(c, b, listOf(text("m1", "Não perturbe"), text("m2", "Pessoal"), text("m3", "Dormir"), text("m4", "só eu")))
                },
                CutLayer("recorte1", 0, full(), over = "foto1"),
            )
        },
        // 3. Foto inteira, três fotos em preto e branco com moldura e a pessoa saltando por cima
        Template("trio", "Trio", 4, cuts = listOf(0)) {
            val t = h * 0.118f; val b = t + 410f
            listOf(
                PhotoLayer("foto1", 0, full()),
                PhotoLayer("foto2", 1, box(26f, t, 330f, b), gray = true, border = 5f, borderColor = accent),
                PhotoLayer("foto3", 2, box(348f, t, 652f, b), gray = true, border = 5f, borderColor = accent),
                PhotoLayer("foto4", 3, box(670f, t, 974f, b), gray = true, border = 5f, borderColor = accent),
                CutLayer("recorte1", 0, full(), over = "foto1"),
            )
        },
        // 4. Quatro fotos em xadrez: duas inteiras, duas com respiro de cor, tampinha no meio
        Template("xadrez", "Xadrez", 4, texts = listOf(Triple("tampa", "Tampinha", "bom dia"))) {
            val m = h / 2; val flip = rnd.nextBoolean()
            fun wide(col: Int, row: Int) = box(col * 500f, row * m, col * 500f + 500f, row * m + m)
            fun inset(col: Int, row: Int) = wide(col, row).apply { inset(63f, m * 0.125f) }
            val a = if (flip) 1 else 0
            listOf(
                BackLayer("fundo", full(), false, accent),
                PhotoLayer("foto1", 0, wide(a, 0)), PhotoLayer("foto2", 1, inset(1 - a, 0)),
                PhotoLayer("foto3", 2, inset(a, 1)), PhotoLayer("foto4", 3, wide(1 - a, 1)),
                StickerLayer("tampa", "Tampinha", box(408f, m - 92f, 592f, m + 92f), vary(14f), listOf("tampa")) { c, b -> cap(c, b, accent, text("tampa", "bom dia")) },
            )
        },
        // 5. Pessoa recortada grande cortada pela borda, com duas fotos organizadas ao lado
        Template("editorial", "Editorial", 3, cuts = listOf(0)) {
            val flip = rnd.nextInt(3) == 0
            fun b(l: Float, t: Float, r: Float, bt: Float) = if (flip) box(1000f - r, t, 1000f - l, bt) else box(l, t, r, bt)
            listOf(
                BackLayer("fundo", full(), false, accent),
                PhotoLayer("foto2", 1, b(258f, h * 0.075f, 850f, h * 0.302f)),
                PhotoLayer("foto3", 2, b(363f, h * 0.333f, 955f, h * 0.925f)),
                CutLayer("recorte1", 0, b(-190f, -h * 0.06f, 400f, h * 1.02f)),
            )
        },
        // 6. Capa de revista: palavra gigante atrás da pessoa
        Template(
            "capa", "Capa", 1, cuts = listOf(0),
            texts = listOf(Triple("titulo", "Título", "HOJE"), Triple("frase", "Frase", "um dia comum, bem vivido")),
        ) {
            listOf(
                PhotoLayer("foto1", 0, full()),
                StickerLayer("titulo", "Título", box(40f, h * 0.05f, 960f, h * 0.05f + 400f), 0f, listOf("titulo")) { c, b -> title(c, b, text("titulo", "HOJE"), accent) },
                CutLayer("recorte1", 0, full(), over = "foto1"),
                StickerLayer("frase", "Frase", box(60f, h * 0.86f, 940f, h * 0.86f + 120f), -3f, listOf("frase")) { c, b -> script(c, b, text("frase", "um dia comum, bem vivido"), Colors.PAPER) },
            )
        },
        // 7. Fotos reveladas jogadas em cima do papel
        Template("reveladas", "Reveladas", 3, texts = listOf(Triple("frase", "Frase", "guarda essa"))) {
            val w = 500f; val hh = 600f
            val y = (h - 1333f) / 2
            listOf(
                BackLayer("fundo", full(), true, accent),
                PhotoLayer("foto1", 0, box(60f, y + 70f, 60f + w, y + 70f + hh), border = 24f, bottomBorder = 92f, borderColor = Colors.PAPER, angle = -6f + vary(3f), shadow = true),
                PhotoLayer("foto2", 1, box(440f, y + 330f, 440f + w, y + 330f + hh), border = 24f, bottomBorder = 92f, borderColor = Colors.PAPER, angle = 5f + vary(3f), shadow = true),
                PhotoLayer("foto3", 2, box(110f, y + 680f, 110f + w, y + 680f + hh), border = 24f, bottomBorder = 92f, borderColor = Colors.PAPER, angle = -2f + vary(4f), shadow = true),
                StickerLayer("estrelas", "Estrelas", box(700f, y + 90f, 900f, y + 290f), vary(20f)) { c, b -> stars(c, b, page.seed) },
                StickerLayer("frase", "Frase", box(600f, y + 1050f, 980f, y + 1200f), -8f, listOf("frase")) { c, b -> script(c, b, text("frase", "guarda essa"), if (Colors.luma(accent) > 0.6f) Colors.INK else Colors.PAPER) },
            )
        },
        // 8. Uma foto grande com três detalhes em tira
        Template("tira", "Tira", 4) {
            val flip = rnd.nextBoolean(); val g = 28f
            val x = if (flip) 1000f - 660f - g else g; val sx = if (flip) g else 660f + 2 * g
            val sw = 1000f - 660f - 3 * g; val sh = (h - 4 * g) / 3
            listOf(
                BackLayer("fundo", full(), false, accent),
                PhotoLayer("foto1", 0, box(x, g, x + 660f, h - g)),
                PhotoLayer("foto2", 1, box(sx, g, sx + sw, g + sh)),
                PhotoLayer("foto3", 2, box(sx, 2 * g + sh, sx + sw, 2 * g + 2 * sh), gray = true),
                PhotoLayer("foto4", 3, box(sx, 3 * g + 2 * sh, sx + sw, 3 * g + 3 * sh)),
                StickerLayer("foco", "Foco", box(x + 200f, h * 0.3f, x + 460f, h * 0.3f + 250f)) { c, b -> focus(c, b) },
            )
        },
    )

    fun byId(id: String) = all.first { it.id == id }
}
